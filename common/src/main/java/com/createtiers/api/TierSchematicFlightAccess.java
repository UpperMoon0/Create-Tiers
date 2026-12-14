package com.createtiers.api;

import java.util.UUID;
import net.minecraft.core.BlockPos;

/** Durable transaction identity carried with native serialized flight data. */
public interface TierSchematicFlightAccess {
    UUID createtiers$flightTransaction();
    BlockPos createtiers$flightOrigin();
    String createtiers$legacyFingerprint();
    void createtiers$setFlightTransaction(UUID id, BlockPos origin);
}
