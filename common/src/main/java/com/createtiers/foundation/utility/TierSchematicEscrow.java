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
import java.util.UUID;

/** Dimension-owned recovery queue. No cannon or force-loaded chunk is required. */
final class TierSchematicEscrow {
    private static final int RECORDS_PER_TICK = 8;
    private static final int STACKS_PER_RECORD = 16;
    private final ArrayDeque<CompoundTag> entries = new ArrayDeque<>();
    private final List<CompoundTag> conflicts = new java.util.ArrayList<>();
    private CompoundTag active;

    static UUID transaction(CompoundTag tag) {
        if (!tag.hasUUID("CreateTiersTransaction"))
            tag.putUUID("CreateTiersTransaction", UUID.randomUUID());
        return tag.getUUID("CreateTiersTransaction");
    }

    void holdFlight(BlockPos origin, CompoundTag payload) {
        CompoundTag entry = new CompoundTag();
        entry.putLong("Origin", origin.asLong());
        // Share the payload until the current server-thread operation returns.
        // Removal can reenter placement/refund from a block or entity callback.
        entry.put("Flight", payload);
        entry.putUUID("CreateTiersTransaction", transaction(payload));
        entries.addLast(entry);
    }

    void holdItems(ServerLevel level, BlockPos origin, List<ItemStack> stacks, UUID parent) {
        ListTag items = new ListTag();
        for (ItemStack stack : stacks)
            if (!stack.isEmpty()) items.add(TierSchematicRecovery.save(level, stack));
        if (items.isEmpty()) return;
        CompoundTag entry = new CompoundTag();
        entry.putLong("Origin", origin.asLong());
        entry.put("Items", items);
        entry.putUUID("CreateTiersTransaction", parent == null ? UUID.randomUUID() : parent);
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
                UUID id = transaction(entry);
                var journal = TierSchematicJournal.get(level);
                if (journal.isDiscarded(id)) { complete = true; continue; }
                if (journal.isAmbiguous(id) || journal.blockedAt(level, origin)) {
                    // Retain the complete receipt until an operator reconciles it.
                    continue;
                }
                if (!journal.isAdmitted(id) && !journal.admit(level, id, origin, origin, "resume-escrow", entry.toString()).ready())
                    continue;
                if (entry.contains("Flight", Tag.TAG_COMPOUND))
                    entry.getCompound("Flight").putUUID("CreateTiersTransaction", id);
                complete = entry.contains("Flight", Tag.TAG_COMPOUND)
                        ? TierSchematicBelts.recoverDetached(level, origin, entry.getCompound("Flight"), dirty)
                        : entry.contains("Items", Tag.TAG_LIST)
                            && deliver(level, origin, entry.getList("Items", Tag.TAG_COMPOUND), id, dirty);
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

    static boolean deliver(ServerLevel level, BlockPos origin, ListTag receipts, UUID parent, Runnable dirty) {
        var journal = TierSchematicJournal.get(level);
        if (journal.isDiscarded(parent)) return true;
        if (journal.isAmbiguous(parent) || journal.blockedAt(level, origin)) return false;
        if (!journal.isAdmitted(parent) && !journal.admit(level, parent, origin, origin, "refund", receipts.toString()).ready()) return false;
        if (receipts.isEmpty()) return true;
        if (!level.isLoaded(origin)) return false;
        int attempts = Math.min(receipts.size(), STACKS_PER_RECORD);
        for (int i = 0; i < attempts; i++) {
            CompoundTag receipt = receipts.getCompound(0);
            if (!receipt.hasUUID("CreateTiersReceipt")) {
                receipt.putUUID("CreateTiersReceipt", UUID.randomUUID());
                dirty.run();
            }
            UUID receiptId = receipt.getUUID("CreateTiersReceipt");
            if (journal.delivered(receiptId)) {
                receipts.remove(0);
                dirty.run();
                continue;
            }
            CompoundTag stackTag = receipt.copy();
            stackTag.remove("CreateTiersReceipt");
            ItemStack stack = TierSchematicRecovery.read(level, stackTag);
            // Keep undecodable receipts for recovery; never invent substitutes.
            if (stack.isEmpty()) return false;
            ItemEntity item = new ItemEntity(level, origin.getX() + .5, origin.getY() + 1.1,
                    origin.getZ() + .5, stack);
            item.setUUID(receiptId);
            item.setDefaultPickUpDelay();
            if (!level.addFreshEntity(item)) return false;
            journal.delivered(parent, receiptId, stackTag.toString());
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
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i).copy();
            transaction(entry);
            recovery.entries.addLast(entry);
        }
        ListTag blocked = tag.getList("Conflicts", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocked.size(); i++) {
            CompoundTag entry = blocked.getCompound(i).copy();
            transaction(entry);
            recovery.conflicts.add(entry);
        }
        return recovery;
    }

    List<CompoundTag> inspect(int page, int size) {
        if (page < 0 || size <= 0) return List.of();
        return java.util.stream.Stream.concat(entries.stream(), conflicts.stream())
                .skip((long) page * size).limit(size).map(CompoundTag::copy).toList();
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
