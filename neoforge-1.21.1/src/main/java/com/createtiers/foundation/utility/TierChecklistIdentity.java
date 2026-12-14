package com.createtiers.foundation.utility;

import net.minecraft.world.item.ItemStack;

/** Exact loader-native stack equality for strict schematic predicates, ignoring count. */
final class TierChecklistIdentity {
    private TierChecklistIdentity() {}

    static Object strict(ItemStack stack) {
        return new Strict(stack.copy());
    }

    private static final class Strict {
        private final ItemStack stack;
        private final int hash;

        Strict(ItemStack stack) {
            this.stack = stack;
            hash = ItemStack.hashItemAndComponents(stack);
        }

        @Override public int hashCode() { return hash; }

        @Override public boolean equals(Object other) {
            return other instanceof Strict strict && ItemStack.isSameItemSameComponents(stack, strict.stack);
        }
    }
}
