package dev.aeronauticsfwa.mixin;

import dev.aeronauticsfwa.AeronauticsFwaCompat;
import dev.aeronauticsfwa.client.PlotMapping;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import fr.madu59.fwa.FancyWorldAnimationsClient;
import java.util.ArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes FWA's render-distance gate accept blocks that live in a Sable plot:
 * the real camera is millions of blocks away from the plot, so FWA would
 * otherwise silently drop every animation for a contraption.
 */
@Mixin(FancyWorldAnimationsClient.class)
public class FancyWorldAnimationsClientMixin {
    @Unique
    private static final ThreadLocal<ArrayList<BlockPos>> AERONAUTICSFWA$POSITION_STACK =
            ThreadLocal.withInitial(ArrayList::new);

    @Unique
    private static boolean aeronauticsfwa$loggedFirstSpoof;

    @Inject(
            method = "onBlockUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Z)V",
            at = @At("HEAD"))
    private static void aeronauticsfwa$pushPosition(
            BlockPos blockPos, BlockState oldState, BlockState newState, boolean propagateChain, CallbackInfo ci) {
        AERONAUTICSFWA$POSITION_STACK.get().add(blockPos);
    }

    @Inject(
            method = "onBlockUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Z)V",
            at = @At("RETURN"))
    private static void aeronauticsfwa$popPosition(
            BlockPos blockPos, BlockState oldState, BlockState newState, boolean propagateChain, CallbackInfo ci) {
        ArrayList<BlockPos> stack = AERONAUTICSFWA$POSITION_STACK.get();
        if (!stack.isEmpty()) {
            stack.remove(stack.size() - 1);
        }
    }

    @Redirect(
            method = "onBlockUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Z)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;getPosition()Lnet/minecraft/world/phys/Vec3;"))
    private static Vec3 aeronauticsfwa$cameraPositionForPlot(Camera camera) {
        Vec3 realPosition = camera.getPosition();
        ArrayList<BlockPos> stack = AERONAUTICSFWA$POSITION_STACK.get();
        if (stack.isEmpty()) {
            return realPosition;
        }

        BlockPos blockPos = stack.get(stack.size() - 1);
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return realPosition;
        }

        ClientSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || PlotMapping.subLevelAt(container, blockPos) == null) {
            return realPosition;
        }

        // Pretend the camera is standing on the animated block so both
        // distance checks in FWA's onBlockUpdate pass.
        if (!aeronauticsfwa$loggedFirstSpoof) {
            aeronauticsfwa$loggedFirstSpoof = true;
            AeronauticsFwaCompat.LOGGER.info(
                    "[aeronauticsfwa] camera gate bypassed for plot block {} - FWA will create its animation",
                    blockPos);
        }
        return Vec3.atCenterOf(blockPos);
    }
}
