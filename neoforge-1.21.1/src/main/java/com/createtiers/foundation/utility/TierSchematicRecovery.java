package com.createtiers.foundation.utility;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Loader-specific serialization of actual extracted stacks, not display identities. */
final class TierSchematicRecovery {
    private TierSchematicRecovery() {}

    static CompoundTag save(Level world, ItemStack stack) {
        return (CompoundTag) stack.save(world.registryAccess());
    }

    static ItemStack read(Level world, CompoundTag tag) {
        return ItemStack.parseOptional(world.registryAccess(), tag);
    }

    static BlockState readState(Level world, CompoundTag tag) {
        return NbtUtils.readBlockState(world.holderLookup(Registries.BLOCK), tag);
    }
}
