package com.createtiers.foundation.utility;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.LongPredicate;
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
