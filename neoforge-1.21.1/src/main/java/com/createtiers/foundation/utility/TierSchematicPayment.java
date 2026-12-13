package com.createtiers.foundation.utility;

import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * One cannon tick's consume-only material reservation. Every slot is reserved
 * at most once per item count, even when addon predicates overlap or aliases
 * do not stack. Failed real extraction never authorizes a shot.
 */
public final class TierSchematicPayment {
    private record Removal(IItemHandler handler, int slot, int count) {}
    private record Reservation(ItemRequirement.StackRequirement required, List<Removal> removals) {}
    private record Receipt(IItemHandler handler, int slot, ItemStack stack) {}

    private final Map<IItemHandler, int[]> reserved = new IdentityHashMap<>();
    private final List<Reservation> reservations = new ArrayList<>();
    private final List<Receipt> receipts = new ArrayList<>();
    private int next;
    private ItemStack missing = ItemStack.EMPTY;

    public void begin() {
        reserved.clear();
        reservations.clear();
        receipts.clear();
        next = 0;
        missing = ItemStack.EMPTY;
    }

    public boolean failed() { return !missing.isEmpty(); }
    public ItemStack missing() { return missing.copy(); }

    public boolean reserve(ItemRequirement.StackRequirement required, List<IItemHandler> handlers) {
        int remaining = required.stack.getCount();
        List<Removal> plan = new ArrayList<>();
        for (IItemHandler handler : handlers) {
            int[] used = reserved.computeIfAbsent(handler, h -> new int[h.getSlots()]);
            for (int slot = 0; slot < used.length && remaining > 0; slot++) {
                ItemStack visible = handler.getStackInSlot(slot);
                if (visible.isEmpty()) continue;
                ItemStack extractable = handler.extractItem(slot, visible.getCount(), true);
                if (extractable.isEmpty() || !required.matches(extractable)) continue;
                int count = Math.min(remaining, Math.max(0, extractable.getCount() - used[slot]));
                if (count == 0) continue;
                plan.add(new Removal(handler, slot, count));
                remaining -= count;
            }
            if (remaining == 0) break;
        }
        if (remaining != 0) return false;
        for (Removal removal : plan) reserved.get(removal.handler())[removal.slot()] += removal.count();
        reservations.add(new Reservation(required, plan));
        return true;
    }

    public boolean consume(ItemRequirement.StackRequirement required, SchematicannonBlockEntity cannon) {
        if (failed()) return false;
        if (next >= reservations.size() || reservations.get(next).required() != required) {
            rollback(required, cannon);
            return false;
        }
        for (Removal removal : reservations.get(next++).removals()) {
            ItemStack extracted = removal.handler().extractItem(removal.slot(), removal.count(), false);
            if (!extracted.isEmpty()) receipts.add(new Receipt(removal.handler(), removal.slot(), extracted));
            if (extracted.getCount() != removal.count() || !required.matches(extracted)) {
                rollback(required, cannon);
                return false;
            }
        }
        return true;
    }

    private void rollback(ItemRequirement.StackRequirement required, SchematicannonBlockEntity cannon) {
        missing = required.stack.copy();
        for (int i = receipts.size() - 1; i >= 0; i--) {
            Receipt receipt = receipts.get(i);
            ItemStack remainder = receipt.handler().insertItem(receipt.slot(), receipt.stack(), false);
            if (!remainder.isEmpty()) remainder = ItemHandlerHelper.insertItemStacked(receipt.handler(), remainder, false);
            if (!remainder.isEmpty()) Block.popResource(cannon.getLevel(), cannon.getBlockPos(), remainder);
        }
        receipts.clear();
    }
}
