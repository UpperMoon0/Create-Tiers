package com.createtiers.api;

import java.util.UUID;

/** A placement lease belongs to one staged belt block entity, not its coordinate. */
public interface TierStagedBeltAccess {
    UUID createtiers$placementOwner();
    void createtiers$clearPlacementOwner(UUID owner);
}
