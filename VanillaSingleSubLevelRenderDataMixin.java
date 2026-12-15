package dev.aeronauticsfwa.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.sublevel.render.vanilla.VanillaSingleSubLevelRenderData;
import fr.madu59.fwa.FancyWorldAnimationsClient;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Multi-block contraptions hide their original block through FWA's
 * {@code RenderChunkRegion} hook, but Sable renders one-block contraptions
 * directly, bypassing that hook. Cancel the single-block draw while FWA owns
 * the block instead.
 */
@Mixin(VanillaSingleSubLevelRenderData.class)
public class VanillaSingleSubLevelRenderDataMixin {
    @Shadow
    private BlockPos singleBlockPos;

    @Inject(method = "renderSingleBlock", at = @At("HEAD"), cancellable = true)
    private void aeronauticsfwa$hideAnimatedBlock(
            RenderType layer,
            VertexConsumer consumer,
            Matrix4f modelView,
            double camX,
            double camY,
            double camZ,
            CallbackInfo ci) {
        if (this.singleBlockPos != null && FancyWorldAnimationsClient.shouldCancelBlockRendering(this.singleBlockPos)) {
            ci.cancel();
        }
    }
}
