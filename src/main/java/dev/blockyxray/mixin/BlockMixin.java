package dev.blockyxray.mixin;

import dev.blockyxray.Xray;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Block.class)
public class BlockMixin {
    @Inject(method = "shouldDrawSide", at = @At("HEAD"), cancellable = true)
    private static void blockyxray$side(BlockState state, BlockState other, Direction side,
                                        CallbackInfoReturnable<Boolean> cir) {
        var keep = Xray.visibleWhileHiding;
        if (keep != null) cir.setReturnValue(keep.contains(state.getBlock()));
    }
}
