package com.createtiers.foundation.utility;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.List;

/** SavedData is scoped to the dimension, not the block entity's lifetime. */
public final class TierSchematicEscrowData extends SavedData {
    public static final String ID = "createtiers_schematic_recovery";
    private final TierSchematicEscrow recovery;

    public TierSchematicEscrowData() { this(new TierSchematicEscrow()); }
    private TierSchematicEscrowData(TierSchematicEscrow recovery) { this.recovery = recovery; }

    public static TierSchematicEscrowData load(CompoundTag tag, HolderLookup.Provider registries) {
        return new TierSchematicEscrowData(TierSchematicEscrow.load(tag));
    }

    public static TierSchematicEscrowData get(ServerLevel level) {
        TierSchematicEscrowData data = level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(TierSchematicEscrowData::new, TierSchematicEscrowData::load), ID);
        if (data.recovery.initialize(level)) data.setDirty();
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return recovery.save(tag);
    }

    public void holdFlight(ServerLevel level, BlockPos origin, CompoundTag data) {
        recovery.holdFlight(level, origin, data);
        setDirty();
    }

    public void holdItems(ServerLevel level, BlockPos origin, List<ItemStack> stacks) {
        holdItems(level, origin, stacks, null);
    }

    public void holdItems(ServerLevel level, BlockPos origin, List<ItemStack> stacks, java.util.UUID parent) {
        if (stacks.isEmpty()) return;
        recovery.holdItems(level, origin, stacks, parent);
        setDirty();
        TierSchematicJournal.get(level).boundary("escrow-publication", parent);
    }

    public static void tick(ServerLevel level) {
        TierSchematicEscrowData data = get(level);
        data.recovery.tick(level, data::setDirty);
    }

    public List<CompoundTag> inspect(int page, int size) { return recovery.inspect(page, size); }

    List<TierSchematicEscrow.EntryView> entriesForInspection(int page, int size) {
        return recovery.entriesForInspection(page, size);
    }

    public void holdLegacyItems(ServerLevel level, BlockPos origin, net.minecraft.nbt.ListTag raw) {
        recovery.holdLegacyItems(level, origin, raw);
        setDirty();
    }

    String details(java.util.UUID id, CompoundTag evidence) { return recovery.details(id, evidence); }

    boolean refundAttached(ServerLevel level, BlockPos origin, CompoundTag payload, Runnable dirty) {
        return recovery.refundAttached(level, origin, payload, dirty, this::setDirty);
    }

    boolean ownsReceipt(java.util.UUID id) { return recovery.ownsReceipt(id); }

    public CompoundTag inspectConflict(java.util.UUID id) { return recovery.inspectConflict(id); }

    public boolean acknowledgeConflict(ServerLevel level, java.util.UUID id, String fingerprint, String operator) {
        return recovery.acknowledgeConflict(level, id, fingerprint, operator, this::setDirty);
    }

    public int conflictsAt(BlockPos pos) { return recovery.conflictsAt(pos); }

    public int pendingAt(BlockPos pos) { return recovery.pendingAt(pos); }
}
