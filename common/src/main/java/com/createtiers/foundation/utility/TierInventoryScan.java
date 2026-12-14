package com.createtiers.foundation.utility;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.LongPredicate;
import java.util.function.Predicate;
import java.util.function.BiPredicate;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;

/**
 * Shared loader-neutral discovery for adjacent schematic inventories.
 * Charge all slot reads (even empty slots) before discovery, each extraction
 * simulation before the call, and let the visitor budget retained snapshots.
 */
public final class TierInventoryScan {
    private TierInventoryScan() {}

    @FunctionalInterface
    public interface SlotReader<H> {
        ItemStack read(H handler, int slot);
    }

    @FunctionalInterface
    public interface Extractor<H> {
        ItemStack simulate(H handler, int slot, int count);
    }

    @FunctionalInterface
    public interface Visitor<H> {
        boolean accept(H handler, int slot, ItemStack extractable);
    }

    @FunctionalInterface
    public interface Inserter<H> {
        ItemStack insert(H handler, int slot, ItemStack stack);
    }

    /** A fresh budget for one independent inventory operation. */
    public static LongPredicate newBudget() {
        return new TierMaterialAllocation.Budget()::trySpend;
    }

    /**
     * Restore the original slot first, then compatible stacks, then empty slots.
     * Return any uninserted items to the caller for durable recovery. Snapshot
     * the reported size once and reserve the worst-case fallback work before
     * touching another slot: handlers can change size during compensation.
     */
    public static <H> ItemStack restoreRemainder(H handler, int originalSlot, ItemStack stack,
            ToIntFunction<H> slotCount, SlotReader<H> reader, Inserter<H> insert,
            BiPredicate<ItemStack, ItemStack> compatible, LongPredicate charge) {
        if (stack.isEmpty() || !charge.test(1)) return stack;
        int count = slotCount.applyAsInt(handler);
        ItemStack remainder = stack.copy();
        if (originalSlot >= 0 && originalSlot < count && charge.test(1))
            remainder = insert.insert(handler, originalSlot, remainder);
        if (remainder.isEmpty() || count < 0 || !charge.test(4L * count))
            return remainder;
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < count && !remainder.isEmpty(); slot++) {
                if (slot == originalSlot) continue;
                ItemStack visible = reader.read(handler, slot);
                if (pass == 0 ? !visible.isEmpty() && compatible.test(visible, remainder) : visible.isEmpty())
                    remainder = insert.insert(handler, slot, remainder);
            }
        }
        return remainder;
    }

    /**
     * Exact one-item external fuel extraction. Preflight every slot read and
     * simulation; inspect the simulated result, and only report real fuel
     * after confirming what the handler actually returned. An inconsistent
     * nonempty result is given back to the caller for compensation.
     */
    public static <H> ItemStack extractOne(H handler, ToIntFunction<H> slotCount,
            SlotReader<H> reader, Extractor<H> simulate, Extractor<H> extract,
            Predicate<ItemStack> test, LongPredicate charge, boolean simulationOnly,
            BiConsumer<Integer, ItemStack> rejected) {
        if (!charge.test(1)) return ItemStack.EMPTY;
        int count = slotCount.applyAsInt(handler);
        if (count < 0 || !charge.test(2L * count)) return ItemStack.EMPTY;
        for (int slot = 0; slot < count; slot++) {
            if (reader.read(handler, slot).isEmpty()) continue;
            ItemStack predicted = simulate.simulate(handler, slot, 1);
            if (predicted.isEmpty() || predicted.getCount() != 1 || !test.test(predicted)) continue;
            if (simulationOnly) return predicted;
            if (!charge.test(1)) return ItemStack.EMPTY;
            ItemStack actual = extract.simulate(handler, slot, 1);
            if (!actual.isEmpty() && actual.getCount() == 1 && test.test(actual)) return actual;
            if (!actual.isEmpty()) rejected.accept(slot, actual);
            return ItemStack.EMPTY;
        }
        return ItemStack.EMPTY;
    }

    private record Inventory<H>(H handler, int slots) {}

    public static <H> boolean scan(Iterable<H> handlers, ToIntFunction<H> slotCount,
            SlotReader<H> reader, Extractor<H> extractor, LongPredicate charge, Visitor<H> visitor) {
        var seen = new IdentityHashMap<H, Boolean>();
        List<Inventory<H>> inventories = new ArrayList<>();

        // Preflight the complete set before touching any slots. A virtual handler
        // may expose Integer.MAX_VALUE slots even when none contains an item.
        for (H handler : handlers) {
            if (!charge.test(1)) return false;
            if (handler == null || seen.put(handler, Boolean.TRUE) != null) continue;
            int count = slotCount.applyAsInt(handler);
            if (count < 0 || !charge.test(count)) return false;
            inventories.add(new Inventory<>(handler, count));
        }

        for (Inventory<H> inventory : inventories) {
            H handler = inventory.handler();
            for (int slot = 0; slot < inventory.slots(); slot++) {
                ItemStack visible = reader.read(handler, slot);
                if (visible.isEmpty()) continue;
                if (!charge.test(1)) return false;
                ItemStack extractable = extractor.simulate(handler, slot, visible.getCount());
                if (!extractable.isEmpty() && !visitor.accept(handler, slot, extractable)) return false;
            }
        }
        return true;
    }
}
