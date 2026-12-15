package dev.aeronauticsfwa.mixin;

import dev.aeronauticsfwa.client.PlotMapping;
import fr.madu59.fwa.anims.AbstractChainAnimation;
import fr.madu59.fwa.anims.Animation;
import fr.madu59.fwa.rendering.AnimationRenderingContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps swinging chains (and hanging lanterns) on contraptions smooth.
 *
 * <p>FWA throttles a chain's pose/light cache by the distance from the player
 * to the animation's block position. For a block inside a Sable plot that
 * distance is measured in plot space, so the pose cache can be refreshed only
 * every 4th-8th frame. When the chain belongs to a sub-level we simply refresh
 * both caches on every rendered frame, which is exactly what FWA does for
 * chains within 256 blocks in the normal world.</p>
 */
@Mixin(AbstractChainAnimation.class)
public abstract class AbstractChainAnimationMixin {
    @Shadow
    protected boolean updatePoses;

    @Shadow
    protected boolean updateLights;

    @Inject(method = "render", at = @At("HEAD"))
    private void aeronauticsfwa$refreshPlotChainCaches(
            AnimationRenderingContext context, CallbackInfo ci) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        if (PlotMapping.subLevelAt(level, ((Animation) (Object) this).getPos()) == null) {
            return;
        }
        this.updatePoses = true;
        this.updateLights = true;
    }
}
