package com.createtiers.api;

import com.createtiers.foundation.utility.TierNetworkSnapshot;

public interface TierNetworkMemberAccess {
    TierNetworkSnapshot.Stored createtiers$storedNetwork();
    void createtiers$recordSuspension(TierNetworkSnapshot.Stored stored);
}
