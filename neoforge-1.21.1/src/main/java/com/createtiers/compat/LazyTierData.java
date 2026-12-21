package com.createtiers.compat;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Per-dimension storage survives CAL removing and recreating its kinetic entities. */
public final class LazyTierData extends LazyTierStore {

    public static LazyTierData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(LazyTierData::new, LazyTierData::load),
                "createtiers_lazy_segments");
    }

    private static LazyTierData load(CompoundTag tag, HolderLookup.Provider registries) {
        LazyTierData data = new LazyTierData();
        data.readSegments(tag);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return writeSegments(tag);
    }
}
