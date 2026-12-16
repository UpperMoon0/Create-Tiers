package com.createtiers.api;

import com.createtiers.foundation.utility.TierNetworkSnapshot;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;

public interface TierNetworkPersistenceAccess {
    float createtiers$tierLimit();
    void createtiers$seed(TierNetworkSnapshot snapshot);
    void createtiers$restoreMember(KineticBlockEntity member, Runnable nativeRestore);
    void createtiers$suspend(KineticBlockEntity member);
    TierNetworkSnapshot.Stored createtiers$snapshotFor(KineticBlockEntity member);
}
