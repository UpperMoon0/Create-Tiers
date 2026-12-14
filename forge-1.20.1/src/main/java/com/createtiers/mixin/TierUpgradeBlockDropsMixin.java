package com.createtiers.mixin;

import com.createtiers.foundation.utility.AttachedTierDrops;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.List;

/** Preserves attached tier data when an ordinary tier-upgraded Create block is broken. */
@Mixin(Block.class)
public abstract class TierUpgradeBlockDropsMixin {

    @Inject(
            method = "getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;)Ljava/util/List;",
            at = @At("RETURN"))
    private static void createtiers$preserveTierSimple(BlockState state, ServerLevel level, BlockPos pos,
            @Nullable BlockEntity blockEntity, CallbackInfoReturnable<List<ItemStack>> cir) {
        createtiers$preserve(state, blockEntity, cir.getReturnValue());
    }

    @Inject(
            method = "getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)Ljava/util/List;",
            at = @At("RETURN"))
    private static void createtiers$preserveTierWithTool(BlockState state, ServerLevel level, BlockPos pos,
            @Nullable BlockEntity blockEntity, @Nullable Entity entity, ItemStack tool,
            CallbackInfoReturnable<List<ItemStack>> cir) {
        createtiers$preserve(state, blockEntity, cir.getReturnValue());
    }

    private static void createtiers$preserve(BlockState state, @Nullable BlockEntity blockEntity, List<ItemStack> drops) {
        AttachedTierDrops.preserve(state, blockEntity, drops);
    }
}
