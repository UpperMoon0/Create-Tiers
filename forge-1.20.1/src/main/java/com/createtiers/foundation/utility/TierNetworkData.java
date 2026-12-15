package com.createtiers.foundation.utility;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Only a generation recorded independently in this dimension may supply offline power. */
public final class TierNetworkData extends TierNetworkAuthority {

    public static TierNetworkData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TierNetworkData::load, TierNetworkData::new,
                "createtiers_networks");
    }

    private static TierNetworkData load(CompoundTag tag) {
        TierNetworkData data = new TierNetworkData();
        data.readAuthority(tag);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        return writeAuthority(tag);
    }
}
