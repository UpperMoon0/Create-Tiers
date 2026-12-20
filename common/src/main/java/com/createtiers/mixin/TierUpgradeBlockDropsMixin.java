package com.createtiers.mixin;

import com.createtiers.compat.LazyTierStore;
import com.createtiers.foundation.utility.AttachedTierDrops;
import com.createtiers.foundation.utility.ContraptionTierDrops;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Preserve identity after native loot evaluation, including callers that never
 * enter the static Block.getDrops overloads (for example explosions).
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class TierUpgradeBlockDropsMixin {

    @Inject(method = "getDrops(Lnet/minecraft/world/level/storage/loot/LootParams$Builder;)Ljava/util/List;",
            at = @At("RETURN"))
    private void createtiers$preserveTier(LootParams.Builder params, CallbackInfoReturnable<List<ItemStack>> cir) {
        BlockState state = (BlockState) (Object) this;
        AttachedTierDrops.preserve(state,
                params.getOptionalParameter(LootContextParams.BLOCK_ENTITY), cir.getReturnValue());
        LazyTierStore.drops(state, params, cir.getReturnValue());
        ContraptionTierDrops.preserve(state, params, cir.getReturnValue());
    }
}
