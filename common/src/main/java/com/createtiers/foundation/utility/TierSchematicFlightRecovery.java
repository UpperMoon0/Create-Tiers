package com.createtiers.foundation.utility;

import com.createtiers.api.TierSchematicFlightAccess;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import net.minecraft.server.level.ServerLevel;

/** Assign all legacy IDs before the native flight list can change. */
public final class TierSchematicFlightRecovery {
    private TierSchematicFlightRecovery() {}

    public static void prepare(ServerLevel level, SchematicannonBlockEntity cannon) {
        var journal = TierSchematicJournal.get(level);
        for (int index = 0; index < cannon.flyingBlocks.size(); index++) {
            LaunchedItem flight = cannon.flyingBlocks.get(index);
            var identity = (TierSchematicFlightAccess) flight;
            String legacy = identity.createtiers$legacyFingerprint();
            var id = identity.createtiers$flightTransaction();
            if (id == null) {
                if (legacy != null) {
                    id = TierSchematicIdentity.scoped("legacy-flight", level.dimension().location().toString(),
                            Long.toString(cannon.getBlockPos().asLong()), Integer.toString(index), legacy);
                } else if (flight instanceof LaunchedItem.ForBelt belt && TierSchematicBelts.hasPayload(belt)
                        && belt.data.hasUUID("CreateTiersTransaction")) {
                    id = belt.data.getUUID("CreateTiersTransaction");
                } else id = java.util.UUID.randomUUID();
                identity.createtiers$setFlightTransaction(id, cannon.getBlockPos());
                cannon.setChanged();
            }
            if (flight instanceof LaunchedItem.ForBelt belt && TierSchematicBelts.hasPayload(belt)) {
                if (belt.data.hasUUID("CreateTiersTransaction")
                        && !id.equals(belt.data.getUUID("CreateTiersTransaction"))) {
                    journal.conflict(level, id, cannon.getBlockPos(), flight.target,
                            "Conflicting flight and payment identities");
                    continue;
                }
                belt.data.putUUID("CreateTiersTransaction", id);
            }
            // Legacy flights have no write-ahead proof of inventory/placement
            // ordering. Their fingerprint is serialized even before the journal
            // write completes so a crash cannot turn them into modern flights.
            if (legacy != null)
                journal.conflict(level, id, cannon.getBlockPos(), flight.target,
                        "Legacy unverified flight; reconcile persisted payment and destination. Original NBT fingerprint: " + legacy);
        }
    }
}
