package dev.aeronauticsfwa.mixin;

import dev.aeronauticsfwa.client.PlotMapping;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import fr.madu59.fwa.anims.Animation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes two things FWA normally derives from the animation's own position, but
 * which are wrong for blocks that live in a Sable plot ~160,000 blocks away
 * from the real world:
 *
 * <ul>
 *   <li>light is sampled at the plot position and Sable's sky-light scaling is
 *       applied, so an animation does not glow inside a dark hangar;</li>
 *   <li>the distance to the player is measured against the contraption's
 *       interpolated world position, so swinging chain animations keep their
 *       normal update rate instead of being treated as 160k blocks away.</li>
 * </ul>
 */
@Mixin(Animation.class)
public class AnimationMixin {
    @Inject(
            method = "getLight(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)I",
            at = @At("HEAD"),
            cancellable = true)
    private void aeronauticsfwa$scalePlotLight(
            BlockPos pos, BlockState state, CallbackInfoReturnable<Integer> cir) {
        ClientLevel level = Minecraft.getInstance().level;
        ClientSubLevel subLevel = PlotMapping.subLevelAt(level, pos);
        if (subLevel != null) {
            cir.setReturnValue(subLevel.scaleLightColor(LevelRenderer.getLightColor(level, state, pos)));
        }
    }

    @Inject(
            method = "getLight(Lnet/minecraft/core/BlockPos;)I",
            at = @At("HEAD"),
            cancellable = true)
    private void aeronauticsfwa$scalePlotLight(BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        ClientLevel level = Minecraft.getInstance().level;
        ClientSubLevel subLevel = PlotMapping.subLevelAt(level, pos);
        if (subLevel != null) {
            cir.setReturnValue(subLevel.scaleLightColor(LevelRenderer.getLightColor(level, pos)));
        }
    }

    @Inject(method = "distanceToPlayer", at = @At("HEAD"), cancellable = true)
    private void aeronauticsfwa$plotDistanceToPlayer(CallbackInfoReturnable<Double> cir) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || Minecraft.getInstance().player == null) {
            return;
        }
        ClientSubLevel subLevel = PlotMapping.subLevelAt(level, ((Animation) (Object) this).getPos());
        if (subLevel == null) {
            return;
        }
        AABB plotBounds = ((Animation) (Object) this).getBoundingBox();
        if (plotBounds == null) {
            plotBounds = new AABB(((Animation) (Object) this).getPos());
        }
        Pose3dc pose = subLevel.renderPose();
        AABB worldBounds = PlotMapping.transformBox(plotBounds, pose);
        Vec3 playerPos = Minecraft.getInstance().player.position();
        cir.setReturnValue(worldBounds.distanceToSqr(playerPos));
    }
}
