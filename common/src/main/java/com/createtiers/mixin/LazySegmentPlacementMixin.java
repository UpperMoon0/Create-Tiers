package com.createtiers.mixin;

import com.createtiers.compat.LazyTierStore;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public abstract class LazySegmentPlacementMixin {
    @Inject(method = "placeBlock", at = @At("RETURN"))
    private void createtiers$placeSegment(BlockPlaceContext context, BlockState state,
                                         CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ())
            LazyTierStore.placed(context.getLevel(), context.getClickedPos(), context.getItemInHand());
    }
}
