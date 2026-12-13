package com.createtiers.mixin;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.foundation.utility.AttachedTierTransfer;
import com.createtiers.foundation.utility.BeltPulleySourcePolicy;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltSlicer;
import com.simibubi.create.content.kinetics.belt.BeltHelper;
import com.tterrag.registrate.util.entry.BlockEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Keeps each consumed, moved or refunded shaft identity attached to its pulley
 * throughout shortening, extension, merging and splitting.
 */
@Mixin(value = BeltSlicer.class, remap = false)
public abstract class BeltSlicerMixin {

    @Unique
    private record PulleySource(Tier attachedTier, ResourceLocation blockId) {
    }

    @Unique
    private static final ThreadLocal<PulleySource> CREATETIERS$SHORTENED_ENDPOINT_SOURCE = new ThreadLocal<>();

    @Unique
    private static final ThreadLocal<ItemStack> CREATETIERS$SHORTENED_PULLEY_REFUND =
            ThreadLocal.withInitial(() -> ItemStack.EMPTY);

    @Unique
    private static final ThreadLocal<Deque<ItemStack>> CREATETIERS$SPLIT_SOURCES =
            ThreadLocal.withInitial(ArrayDeque::new);

    @Unique
    private static final ThreadLocal<ItemStack> CREATETIERS$SPLIT_CANDIDATE = new ThreadLocal<>();

    @Unique
    private record ConnectorSources(BlockPos pos, BlockPos next, ItemStack source, ItemStack other) {}

    @Unique
    private static final ThreadLocal<ConnectorSources> CREATETIERS$CONNECTOR_SOURCES = new ThreadLocal<>();

    @Inject(method = "useWrench", at = @At("HEAD"))
    private static void createtiers$captureEndpointSource(
            BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit, BeltSlicer.Feedback feedback,
            CallbackInfoReturnable<?> cir) {
        CREATETIERS$SHORTENED_ENDPOINT_SOURCE.set(createtiers$captureSource(level.getBlockEntity(pos)));
        CREATETIERS$SPLIT_SOURCES.get().clear();
        CREATETIERS$SPLIT_CANDIDATE.remove();
    }

    @Redirect(
            method = "useWrench",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;switchToBlockState(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",
                    ordinal = 0))
    private static void createtiers$moveEndpointSourceAndCapturePulleyRefund(
            Level level, BlockPos pos, BlockState newState) {
        BlockState oldState = level.getBlockState(pos);
        ItemStack refund = ItemStack.EMPTY;

        if (AllBlocks.BELT.has(oldState)
                && oldState.hasProperty(BeltBlock.PART)
                && oldState.getValue(BeltBlock.PART) == BeltPart.PULLEY) {
            refund = BeltPulleySourcePolicy.sourceStack(level.getBlockEntity(pos));
        }

        CREATETIERS$SHORTENED_PULLEY_REFUND.set(refund);
        KineticBlockEntity.switchToBlockState(level, pos, newState);
        createtiers$replaceSource(level, pos, CREATETIERS$SHORTENED_ENDPOINT_SOURCE.get());
    }

    @ModifyArg(
            method = "useWrench",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Inventory;placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;)V",
                    remap = true,
                    ordinal = 0),
            index = 0)
    private static ItemStack createtiers$refundOverwrittenPulleySource(ItemStack createRefund) {
        ItemStack source = CREATETIERS$SHORTENED_PULLEY_REFUND.get();
        CREATETIERS$SHORTENED_PULLEY_REFUND.remove();
        return source.isEmpty() ? createRefund : source;
    }

    @Inject(method = "useWrench", at = @At("RETURN"))
    private static void createtiers$clearShorteningState(CallbackInfoReturnable<?> cir) {
        CREATETIERS$SHORTENED_ENDPOINT_SOURCE.remove();
        CREATETIERS$SHORTENED_PULLEY_REFUND.remove();
        CREATETIERS$SPLIT_SOURCES.remove();
        CREATETIERS$SPLIT_CANDIDATE.remove();
    }

    @Redirect(method = "useWrench", at = @At(value = "INVOKE",
            target = "Lcom/tterrag/registrate/util/entry/BlockEntry;isIn(Lnet/minecraft/world/item/ItemStack;)Z"))
    private static boolean createtiers$acceptIntrinsicSplitShaft(BlockEntry<?> entry, ItemStack stack) {
        boolean accepted = entry.isIn(stack)
                || entry == AllBlocks.SHAFT && BeltPulleySourcePolicy.isShaftStack(stack);
        CREATETIERS$SPLIT_CANDIDATE.set(accepted ? stack : ItemStack.EMPTY);
        return accepted;
    }

    @Redirect(method = "useWrench", at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I"))
    private static int createtiers$captureConsumedSplitShafts(int available, int required) {
        int taken = Math.min(available, required);
        ItemStack candidate = CREATETIERS$SPLIT_CANDIDATE.get();
        if (taken > 0 && candidate != null && !candidate.isEmpty()) {
            ItemStack exact = candidate.copy();
            exact.setCount(taken);
            CREATETIERS$SPLIT_SOURCES.get().addLast(exact);
        }
        return taken;
    }

    @Redirect(method = "useWrench", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;)V",
                    remap = true,
            ordinal = 1))
    private static void createtiers$refundUnsuccessfulSplit(Inventory inventory, ItemStack ignoredPlainRefund) {
        Deque<ItemStack> sources = CREATETIERS$SPLIT_SOURCES.get();
        while (!sources.isEmpty()) inventory.placeItemBackInInventory(sources.removeFirst());
    }

    @Redirect(method = "useWrench", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;switchToBlockState(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",
            ordinal = 1))
    private static void createtiers$restoreFirstSplitShaft(Level level, BlockPos pos, BlockState state) {
        createtiers$restoreSplitShaft(level, pos, state);
    }

    @Redirect(method = "useWrench", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;switchToBlockState(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",
            ordinal = 2))
    private static void createtiers$restoreSecondSplitShaft(Level level, BlockPos pos, BlockState state) {
        createtiers$restoreSplitShaft(level, pos, state);
    }

    @Unique
    private static void createtiers$restoreSplitShaft(Level level, BlockPos pos, BlockState state) {
        boolean needsShaft = level.getBlockState(pos).getValue(BeltBlock.PART) == BeltPart.MIDDLE;
        KineticBlockEntity.switchToBlockState(level, pos, state);
        Deque<ItemStack> sources = CREATETIERS$SPLIT_SOURCES.get();
        if (level.isClientSide || !needsShaft || sources.isEmpty()) return;
        ItemStack source = sources.getFirst();
        BeltPulleySourcePolicy.restoreStack(level, pos, source);
        source.shrink(1);
        if (source.isEmpty()) sources.removeFirst();
    }

    @Inject(method = "useConnector", at = @At("HEAD"))
    private static void createtiers$captureConnectorSources(BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit, BeltSlicer.Feedback feedback,
            CallbackInfoReturnable<?> cir) {
        BlockPos vector = BlockPos.containing(BeltHelper.getBeltVector(state));
        BlockPos next = state.getValue(BeltBlock.PART) == BeltPart.START ? pos.subtract(vector) : pos.offset(vector);
        CREATETIERS$CONNECTOR_SOURCES.set(new ConnectorSources(pos.immutable(), next,
                BeltPulleySourcePolicy.sourceStack(level.getBlockEntity(pos)),
                BeltPulleySourcePolicy.sourceStack(level.getBlockEntity(next))));
    }

    @Redirect(method = "useConnector", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;switchToBlockState(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"))
    private static void createtiers$removeMovedConnectorSource(Level level, BlockPos pos, BlockState state) {
        KineticBlockEntity.switchToBlockState(level, pos, state);
        if (state.getValue(BeltBlock.PART) == BeltPart.MIDDLE) createtiers$replaceSource(level, pos, null);
    }

    @Redirect(method = "useConnector", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;)V",
                    remap = true,
            ordinal = 0))
    private static void createtiers$refundMergedSources(Inventory inventory, ItemStack ignoredPlainRefund) {
        ConnectorSources sources = CREATETIERS$CONNECTOR_SOURCES.get();
        inventory.placeItemBackInInventory(sources.source());
        inventory.placeItemBackInInventory(sources.other());
    }

    @Inject(method = "useConnector", at = @At("RETURN"))
    private static void createtiers$restoreExtendedSource(BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit, BeltSlicer.Feedback feedback,
            CallbackInfoReturnable<?> cir) {
        ConnectorSources sources = CREATETIERS$CONNECTOR_SOURCES.get();
        CREATETIERS$CONNECTOR_SOURCES.remove();
        if (sources == null || level.isClientSide
                || state.getValue(BeltBlock.PART) == BeltPart.MIDDLE
                || state.getValue(BeltBlock.PART) == BeltPart.PULLEY) return;
        BlockState oldEndpoint = level.getBlockState(sources.pos());
        BlockState newEndpoint = level.getBlockState(sources.next());
        if (AllBlocks.BELT.has(oldEndpoint) && oldEndpoint.getValue(BeltBlock.PART) == BeltPart.MIDDLE
                && AllBlocks.BELT.has(newEndpoint) && newEndpoint.getValue(BeltBlock.PART) != BeltPart.MIDDLE) {
            BeltPulleySourcePolicy.restoreStack(level, sources.next(), sources.source());
        }
    }

    @Unique
    private static PulleySource createtiers$captureSource(BlockEntity blockEntity) {
        if (!(blockEntity instanceof IAttachedTierBlockEntity attachable)) {
            return new PulleySource(null, null);
        }
        Tier tier = attachable.getAttachedTier();
        ResourceLocation sourceId = blockEntity instanceof IReplacementSourceBlockEntity source
                ? source.getCreateTiersReplacementSourceBlockId()
                : null;
        return new PulleySource(tier, sourceId);
    }

    @Unique
    private static void createtiers$replaceSource(Level level, BlockPos pos, PulleySource source) {
        if (level.isClientSide) {
            return;
        }

        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity instanceof IAttachedTierBlockEntity attachable) {
            attachable.clearAttachedTier();
        }
        if (blockEntity instanceof IReplacementSourceBlockEntity provenance) {
            provenance.clearCreateTiersReplacementSourceBlockId();
        }

        if (source != null) {
            AttachedTierTransfer.restore(level, pos, source.attachedTier(), source.blockId());
        }
    }
}
