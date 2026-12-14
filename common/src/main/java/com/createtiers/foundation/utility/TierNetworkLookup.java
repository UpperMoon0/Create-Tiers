package com.createtiers.foundation.utility;

import com.createtiers.mixin.TorquePropagatorNetworkAccessor;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import java.util.Map;

/** Never instantiate a network or load a chunk just to save/unload a member. */
public final class TierNetworkLookup {
    private TierNetworkLookup() {}

    public static KineticNetwork find(KineticBlockEntity be) {
        if (be.getLevel() == null || be.getLevel().isClientSide || !be.hasNetwork()) return null;
        Map<Long, KineticNetwork> networks = TorquePropagatorNetworkAccessor.createtiers$networks().get(be.getLevel());
        return networks == null ? null : networks.get(be.network);
    }

    public static void retireIfEmpty(KineticBlockEntity be, KineticNetwork network) {
        if (!network.members.isEmpty()) return;
        Map<Long, KineticNetwork> networks = TorquePropagatorNetworkAccessor.createtiers$networks().get(be.getLevel());
        if (networks != null) networks.remove(network.id, network);
    }
}
