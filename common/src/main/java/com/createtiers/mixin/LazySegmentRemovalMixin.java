package com.createtiers.mixin;

import com.createtiers.compat.LazyTierStore;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public abstract class LazySegmentRemovalMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void createtiers$removeSegment(BlockPos pos, BlockState next, boolean moving,
                                          CallbackInfoReturnable<BlockState> cir) {
        LazyTierStore.changed(((LevelChunk) (Object) this).getLevel(), pos, cir.getReturnValue(), next);
    }
}
