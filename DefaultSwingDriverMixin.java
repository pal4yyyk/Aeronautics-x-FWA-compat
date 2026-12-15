package dev.aeronauticsfwa.mixin;

import dev.aeronauticsfwa.client.PlotMapping;
import fr.madu59.fwa.api.animations.impl.DefaultSwingDriver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Fixes a floating point precision collapse for swinging blocks inside a Sable
 * plot.
 *
 * <p>FWA derives the per-block swing phase from the block's X/Z:
 * {@code posOffset = x * 0.6 + z * 0.6}. Plot blocks live around twenty
 * million blocks out, so {@code posOffset} is roughly 24,500,000. A Java
 * {@code float} has a step of 2.0 at that magnitude while the time term only
 * advances ~0.03-0.1 per frame, so {@code uniqueTime} stays frozen for a while
 * and then jumps by ~2 radians. The chain therefore appears to snap between a
 * few angles per second instead of swinging smoothly.</p>
 *
 * <p>For plot blocks we pass a wrapped position with the same X/Z modulo 4096,
 * which keeps the per-block phase unique but brings the magnitude back into a
 * range where {@code float} has plenty of precision. Non-plot blocks are left
 * untouched.</p>
 */
@Mixin(DefaultSwingDriver.class)
public class DefaultSwingDriverMixin {
    @ModifyVariable(method = "getSwing", at = @At("HEAD"), argsOnly = true, index = 1)
    private BlockPos aeronauticsfwa$shrinkPlotPosition(BlockPos position) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || position == null) {
            return position;
        }
        if (PlotMapping.subLevelAt(level, position) == null) {
            return position;
        }
        return new BlockPos(position.getX() & 4095, position.getY(), position.getZ() & 4095);
    }
}
