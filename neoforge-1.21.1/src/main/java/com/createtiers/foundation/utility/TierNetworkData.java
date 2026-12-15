package com.createtiers.foundation.utility;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Only a generation recorded independently in this dimension may supply offline power. */
public final class TierNetworkData extends TierNetworkAuthority {

    public static TierNetworkData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(TierNetworkData::new, TierNetworkData::load),
                "createtiers_networks");
    }

    private static TierNetworkData load(CompoundTag tag, HolderLookup.Provider registries) {
        TierNetworkData data = new TierNetworkData();
        data.readAuthority(tag);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return writeAuthority(tag);
    }
}
