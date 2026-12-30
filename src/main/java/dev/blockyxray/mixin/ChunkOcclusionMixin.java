package dev.blockyxray.mixin;

import dev.blockyxray.Xray;
import net.minecraft.client.render.chunk.ChunkOcclusionDataBuilder;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkOcclusionDataBuilder.class)
public class ChunkOcclusionMixin {
    @Inject(method = "markClosed", at = @At("HEAD"), cancellable = true)
    private void blockyxray$open(BlockPos pos, CallbackInfo ci) {
        if (Xray.visibleWhileHiding != null) ci.cancel();
    }
}
