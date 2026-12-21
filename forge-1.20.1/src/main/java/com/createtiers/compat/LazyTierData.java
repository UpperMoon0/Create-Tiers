package com.createtiers.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Per-dimension storage survives CAL removing and recreating its kinetic entities. */
public final class LazyTierData extends LazyTierStore {

    public static LazyTierData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(LazyTierData::load, LazyTierData::new,
                "createtiers_lazy_segments");
    }

    private static LazyTierData load(CompoundTag tag) {
        LazyTierData data = new LazyTierData();
        data.readSegments(tag);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        return writeSegments(tag);
    }
}
