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
            hash = 31 * System.identityHashCode(stack.getItem()) + java.util.Objects.hashCode(stack.getTag());
        }

        @Override public int hashCode() { return hash; }

        @Override public boolean equals(Object other) {
            return other instanceof Strict strict && ItemStack.isSameItemSameTags(stack, strict.stack);
        }
    }
}
