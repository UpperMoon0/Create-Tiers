package com.createtiers.foundation.utility;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.UUID;

/** Only a generation recorded independently in this dimension may supply offline power. */
public final class TierNetworkData extends SavedData {
    private final CompoundTag generations = new CompoundTag();

    public static TierNetworkData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(TierNetworkData::new, TierNetworkData::load),
                "createtiers_networks");
    }

    private static TierNetworkData load(CompoundTag tag, HolderLookup.Provider registries) {
        TierNetworkData data = new TierNetworkData();
        data.generations.merge(tag.getCompound("Generations"));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("Generations", generations.copy());
        return tag;
    }

    public boolean matches(long id, UUID generation) {
        String key = Long.toString(id);
        return generations.hasUUID(key) && generations.getUUID(key).equals(generation);
    }

    public void record(long id, UUID generation) {
        if (matches(id, generation)) return;
        generations.putUUID(Long.toString(id), generation);
        setDirty();
    }

    public void invalidate(long id) {
        String key = Long.toString(id);
        if (!generations.contains(key)) return;
        generations.remove(key);
        setDirty();
    }
}
