package com.createtiers.foundation.utility;

import com.createtiers.CreateTiers;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.List;

/** Dimension-owned recovery queue. No cannon or force-loaded chunk is required. */
final class TierSchematicEscrow {
    private static final int RECORDS_PER_TICK = 8;
    private static final int STACKS_PER_RECORD = 16;
    private final ArrayDeque<CompoundTag> entries = new ArrayDeque<>();
    private final List<CompoundTag> conflicts = new java.util.ArrayList<>();
    private CompoundTag active;

    void holdFlight(BlockPos origin, CompoundTag payload) {
        CompoundTag entry = new CompoundTag();
        entry.putLong("Origin", origin.asLong());
        // Share the payload until the current server-thread operation returns.
        // Removal can reenter placement/refund from a block or entity callback.
        entry.put("Flight", payload);
        entries.addLast(entry);
    }

    void holdItems(ServerLevel level, BlockPos origin, List<ItemStack> stacks) {
        ListTag items = new ListTag();
        for (ItemStack stack : stacks)
            if (!stack.isEmpty()) items.add(TierSchematicRecovery.save(level, stack));
        if (items.isEmpty()) return;
        CompoundTag entry = new CompoundTag();
        entry.putLong("Origin", origin.asLong());
        entry.put("Items", items);
        entries.addLast(entry);
    }

    void tick(ServerLevel level, Runnable dirty) {
        // Rotate pending entries fairly: an unloaded destination or canceled
        // entity spawn must not block recovery at unrelated positions.
        if (active != null) return;
        int attempts = Math.min(entries.size(), RECORDS_PER_TICK);
        for (int i = 0; i < attempts; i++) {
            CompoundTag entry = entries.removeFirst();
            active = entry;
            BlockPos origin = BlockPos.of(entry.getLong("Origin"));
            boolean complete = false;
            try {
                complete = entry.contains("Flight", Tag.TAG_COMPOUND)
                        ? TierSchematicBelts.recoverDetached(level, origin, entry.getCompound("Flight"), dirty)
                        : entry.contains("Items", Tag.TAG_LIST)
                            && deliver(level, origin, entry.getList("Items", Tag.TAG_COMPOUND), dirty);
            } finally {
                if (complete) {
                    CompoundTag flight = entry.getCompound("Flight");
                    if (flight.contains(TierSchematicBelts.CONFLICT, Tag.TAG_COMPOUND)) {
                        conflicts.add(entry);
                        CompoundTag detail = flight.getCompound(TierSchematicBelts.CONFLICT);
                        CreateTiers.LOGGER.warn("Schematic belt rollback conflict at {} (cannon {}): {}. "
                                        + "Payment retained in createtiers_schematic_recovery Conflicts; no automatic refund.",
                                BlockPos.of(detail.getLong("Position")), origin, detail.getString("Reason"));
                    }
                    dirty.run();
                } else entries.addLast(entry);
                active = null;
            }
        }
    }

    static boolean deliver(ServerLevel level, BlockPos origin, ListTag receipts, Runnable dirty) {
        if (receipts.isEmpty()) return true;
        if (!level.isLoaded(origin)) return false;
        int attempts = Math.min(receipts.size(), STACKS_PER_RECORD);
        for (int i = 0; i < attempts; i++) {
            ItemStack stack = TierSchematicRecovery.read(level, receipts.getCompound(0));
            // Keep undecodable receipts for recovery; never invent substitutes.
            if (stack.isEmpty()) return false;
            ItemEntity item = new ItemEntity(level, origin.getX() + .5, origin.getY() + 1.1,
                    origin.getZ() + .5, stack);
            item.setDefaultPickUpDelay();
            if (!level.addFreshEntity(item)) return false;
            receipts.remove(0);
            dirty.run();
        }
        return receipts.isEmpty();
    }

    CompoundTag save(CompoundTag output) {
        ListTag list = new ListTag();
        if (active != null) list.add(active.copy());
        for (CompoundTag entry : entries) list.add(entry.copy());
        output.put("Pending", list);
        ListTag blocked = new ListTag();
        for (CompoundTag entry : conflicts) blocked.add(entry.copy());
        output.put("Conflicts", blocked);
        return output;
    }

    static TierSchematicEscrow load(CompoundTag tag) {
        TierSchematicEscrow recovery = new TierSchematicEscrow();
        ListTag list = tag.getList("Pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) recovery.entries.addLast(list.getCompound(i).copy());
        ListTag blocked = tag.getList("Conflicts", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocked.size(); i++) recovery.conflicts.add(blocked.getCompound(i).copy());
        return recovery;
    }

    int conflictsAt(BlockPos pos) {
        int count = 0;
        for (CompoundTag entry : conflicts) if (entry.getLong("Origin") == pos.asLong()) count++;
        return count;
    }

    int pendingAt(BlockPos pos) {
        int count = active != null && active.getLong("Origin") == pos.asLong() ? 1 : 0;
        for (CompoundTag entry : entries) if (entry.getLong("Origin") == pos.asLong()) count++;
        return count;
    }
}
