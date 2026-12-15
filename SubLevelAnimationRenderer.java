package dev.aeronauticsfwa.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.aeronauticsfwa.AeronauticsFwaCompat;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import fr.madu59.fwa.Animations;
import fr.madu59.fwa.FancyWorldAnimationsClient;
import fr.madu59.fwa.anims.Animation;
import fr.madu59.fwa.config.SettingsManager;
import fr.madu59.fwa.rendering.AnimationRenderer;
import fr.madu59.fwa.rendering.AnimationRenderingContext;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * Renders FWA animations that belong to blocks inside Sable sub-levels.
 *
 * <p>FWA keeps the animation objects in its normal animation map (so its block
 * hiding mixin keeps working), but its own render pass culls the plot chunks
 * because they live ~20 million blocks away from the camera. This pass picks
 * those animations up, ticks their life cycle and renders them at the
 * contraption's interpolated world pose.</p>
 */
@EventBusSubscriber(modid = AeronauticsFwaCompat.MOD_ID, value = Dist.CLIENT)
public final class SubLevelAnimationRenderer {
    private static final List<PlotAnimation> TO_RENDER = new ArrayList<>();
    private static final List<BlockPos> TO_REMOVE = new ArrayList<>();
    private static final Vector3d WORLD_POS = new Vector3d();
    private static final Map<ClientSubLevelContainer, Boolean> OBSERVED_CONTAINERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean firstRenderLogged;

    private record PlotAnimation(Animation animation, Pose3dc pose) {
    }

    private SubLevelAnimationRenderer() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        if (!SettingsManager.MOD_TOGGLE.getValue()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }

        ClientSubLevelContainer container = PlotMapping.containerAt(level);
        if (container == null || container.getAllSubLevels().isEmpty()) {
            return;
        }
        ensureObserver(container);

        Animations animations = FancyWorldAnimationsClient.animations;
        if (animations.isEmpty()) {
            return;
        }

        double nowTick = FancyWorldAnimationsClient.getPartialTick();
        Vec3 cameraPos = event.getCamera().getPosition();
        Frustum frustum = event.getFrustum();

        int renderDistance = SettingsManager.INFINITE_ANIMATION_RENDER_DISTANCE.getValue();
        double maxDistanceSq = (double) renderDistance * renderDistance;

        TO_RENDER.clear();
        TO_REMOVE.clear();

        for (Map.Entry<Long, Animations.Bucket> entry : animations.entrySet()) {
            Animations.Bucket bucket = entry.getValue();
            if (bucket.isEmpty()) {
                continue;
            }
            // Cheap rejection: the bucket key is a section coordinate, which
            // equals a chunk coordinate in X/Z. Skip everything that is not in
            // Sable's plot grid before touching individual animations.
            if (!container.inBounds(SectionPos.x(entry.getKey()), SectionPos.z(entry.getKey()))) {
                continue;
            }

            for (Animation animation : bucket.getAnimations()) {
                BlockPos plotPos = animation.getPos();
                ClientSubLevel subLevel = PlotMapping.subLevelAt(container, plotPos);
                if (subLevel == null) {
                    continue;
                }

                // Mirror FWA's per-frame life cycle, because FWA's own loop
                // never reaches these plot-space sections.
                if (animation.isForRemoval()) {
                    if ((!animation.hideOriginalBlock() && !animation.hideOriginalBlockEntity())
                            || animation.isApprovedForRemoval(nowTick)) {
                        TO_REMOVE.add(plotPos);
                    }
                } else if (animation.isFinished(nowTick)) {
                    animation.markForRemoval();
                    // Sable intercepts ViewArea#setDirty and forwards plot
                    // sections to the sub-level's render data.
                    minecraft.levelRenderer.setSectionDirty(
                            plotPos.getX() >> 4, plotPos.getY() >> 4, plotPos.getZ() >> 4);
                }

                animation.tick(nowTick);

                // FWA itself additionally tests isOcclusionCulled() here, but
                // that flag is driven by camera ray casts in plot space (e.g.
                // by Entity Culling), which is always "not visible" ~160k
                // blocks away from the real camera. Ignore it and let the
                // normal frustum/distance test below decide instead.
                if (!animation.isRendering()) {
                    continue;
                }

                Pose3dc pose = subLevel.renderPose();
                AABB plotBounds = animation.getBoundingBox();
                if (plotBounds == null) {
                    plotBounds = new AABB(plotPos);
                }
                AABB bounds = PlotMapping.transformBox(plotBounds, pose);
                if (cameraPos.distanceToSqr(bounds.getCenter()) > maxDistanceSq) {
                    continue;
                }
                if (frustum != null && !frustum.isVisible(bounds)) {
                    continue;
                }

                TO_RENDER.add(new PlotAnimation(animation, pose));
            }
        }

        if (!TO_RENDER.isEmpty()) {
            if (!firstRenderLogged) {
                firstRenderLogged = true;
                AeronauticsFwaCompat.LOGGER.info(
                        "[aeronauticsfwa] rendering {} plot animation(s), first at {}",
                        TO_RENDER.size(), TO_RENDER.get(0).animation().getPos());
            }
            AnimationRenderingContext context = new AnimationRenderingContext(
                    event.getPoseStack(),
                    cameraPos,
                    minecraft.renderBuffers().bufferSource(),
                    frustum,
                    nowTick,
                    false);

            AnimationRenderer.prepareFrame(context);
            for (PlotAnimation plotAnimation : TO_RENDER) {
                plotAnimation.animation().updateCache();
                renderAnimation(plotAnimation, context);
            }
            AnimationRenderer.renderBuffers();
        }

        for (BlockPos pos : TO_REMOVE) {
            animations.removeAt(pos);
        }
    }

    /**
     * A removed sub-level gives its plot cell back to Sable, which may reuse
     * those coordinates. Drop FWA animations belonging to the old plot so they
     * cannot hide or animate blocks of a future contraption there.
     */
    private static void ensureObserver(ClientSubLevelContainer container) {
        if (OBSERVED_CONTAINERS.putIfAbsent(container, Boolean.TRUE) != null) {
            return;
        }
        container.addObserver(new SubLevelObserver() {
            @Override
            public void onSubLevelRemoved(SubLevel subLevel, SubLevelRemovalReason reason) {
                LevelPlot plot = subLevel.getPlot();
                if (plot == null) {
                    return;
                }
                Animations animations = FancyWorldAnimationsClient.animations;
                if (animations.isEmpty()) {
                    return;
                }
                List<BlockPos> stale = new ArrayList<>();
                for (Animations.Bucket bucket : animations.values()) {
                    for (Animation animation : bucket.getAnimations()) {
                        BlockPos pos = animation.getPos();
                        if (plot.contains(pos.getX(), pos.getZ())) {
                            stale.add(pos);
                        }
                    }
                }
                for (BlockPos pos : stale) {
                    animations.removeAt(pos);
                }
            }
        });
    }

    private static void renderAnimation(PlotAnimation plotAnimation, AnimationRenderingContext context) {
        Animation animation = plotAnimation.animation();
        Pose3dc pose = plotAnimation.pose();
        PlotMapping.toWorld(animation.getPos(), pose, WORLD_POS);

        Vec3 cameraPos = context.getCameraPos();
        PoseStack poseStack = context.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(
                WORLD_POS.x - cameraPos.x,
                WORLD_POS.y - cameraPos.y,
                WORLD_POS.z - cameraPos.z);
        poseStack.mulPose(new Quaternionf(pose.orientation()));
        animation.render(context);
        poseStack.popPose();
    }
}
