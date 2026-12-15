package com.createtiers.mixin;

import com.createtiers.content.kinetics.TieredPoweredShaftBlock;
import com.createtiers.content.kinetics.TieredShaftBlock;
import com.createtiers.foundation.utility.ContraptionTierDrops;
import com.createtiers.foundation.utility.TierContraptionShafts;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.Contraption;
import com.tterrag.registrate.util.entry.BlockEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.apache.commons.lang3.tuple.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Iterator;

@Mixin(value = Contraption.class, remap = false)
public abstract class TierContraptionMixin {

    // Normalize before Create tries to construct BRACKETED_KINETIC using a
    // powered state. NeoForge validates the block entity/state pairing at
    // construction time, so a RETURN hook is already too late.
    @Inject(method = "capture", at = @At("HEAD"), cancellable = true)
    private void createtiers$normalizePoweredShaft(Level world, BlockPos pos,
            CallbackInfoReturnable<Pair<StructureBlockInfo, BlockEntity>> cir) {
        BlockState live = world.getBlockState(pos);
        if (!(live.getBlock() instanceof TieredPoweredShaftBlock)) return;
        BlockState ordinary = TierContraptionShafts.normalize(live);
        BlockEntity entity = ((TieredShaftBlock) ordinary.getBlock()).newBlockEntity(pos, ordinary);
        if (entity == null) throw new IllegalStateException("Missing ordinary tiered shaft block entity");
        // The powered BE is a generator bound to a world engine. None of that
        // runtime NBT belongs to a new ordinary shaft on a moving contraption.
        CompoundTag tag = new CompoundTag();
        tag.putString("id", BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).toString());
        cir.setReturnValue(Pair.of(new StructureBlockInfo(pos, ordinary, tag), entity));
    }

    @WrapOperation(method = "removeBlocksFromWorld", at = @At(value = "INVOKE",
            target = "Ljava/util/Iterator;remove()V", remap = false))
    private void createtiers$keepNormalizedCapture(Iterator<?> iterator, Operation<Void> original,
            @Local(index = 9) StructureBlockInfo captured, @Local(index = 11) BlockState oldState) {
        // Native Create removes mismatched captured blocks from the contraption.
        // Treat only the exact same-tier powered -> ordinary normalization as equal.
        if (!TierContraptionShafts.matchesRemoval(oldState, captured.state()))
            original.call(iterator);
    }

    @WrapOperation(method = "addBlocksToWorld", at = @At(value = "INVOKE",
            target = "Lcom/tterrag/registrate/util/entry/BlockEntry;has(Lnet/minecraft/world/level/block/state/BlockState;)Z",
            remap = false))
    private boolean createtiers$reevaluateTieredShaft(BlockEntry<?> entry, BlockState state,
            Operation<Boolean> original) {
        return original.call(entry, state) || entry == AllBlocks.SHAFT && state.getBlock() instanceof TieredShaftBlock;
    }

    @WrapOperation(method = "addBlocksToWorld", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;)V",
            remap = true))
    private void createtiers$preserveBlockedDrop(BlockState state, LevelAccessor world, BlockPos pos,
            BlockEntity entity, Operation<Void> original, @Local(index = 9) StructureBlockInfo captured) {
        // The original call is still governed by Create's no-drop option,
        // Minecraft's drop gamerule and authored loot rules.
        ContraptionTierDrops.withCapture(world, pos, state, captured,
                () -> original.call(state, world, pos, entity));
    }
}
