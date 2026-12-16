package com.createtiers.api;

import com.createtiers.foundation.utility.TierNetworkSnapshot;

public interface TierNetworkMemberAccess {
    TierNetworkSnapshot.Stored createtiers$storedNetwork();
    void createtiers$validateSavedSource();
    default boolean createtiers$dormantTransmission() { return false; }
    boolean createtiers$hasNativeReceipt(long networkId);
    void createtiers$recordSuspension(TierNetworkSnapshot.Stored stored);
}
