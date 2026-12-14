package com.createtiers.foundation.utility;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TierNetworkSnapshotTest {
    @Test
    void rawGenerationSurvivesCappedNetworkNbtRoundtrip() {
        var snapshot = new TierNetworkSnapshot(UUID.randomUUID(), 10000, 3, Map.of(512, 1, 4096, 1));
        var stored = new TierNetworkSnapshot.Stored(42L, snapshot, new TierNetworkSnapshot.Member(8000, -1));
        CompoundTag outer = new CompoundTag();
        CompoundTag nativeNetwork = new CompoundTag();
        nativeNetwork.putLong("Id", 42L);
        nativeNetwork.putFloat("Capacity", 512);
        outer.put("Network", nativeNetwork);
        TierNetworkSnapshot.write(outer, stored);
        assertEquals(stored, TierNetworkSnapshot.read(outer));
        assertEquals(512f, TierNetworkSnapshot.read(outer).snapshot().effectiveCapacity());
        assertEquals(10000f, TierNetworkSnapshot.read(outer).snapshot().rawCapacity());
        nativeNetwork.putLong("Id", 99L);
        assertNull(TierNetworkSnapshot.read(outer));
    }

    @Test
    void returningLimitsAreCountedRatherThanPermanentlyRetained() {
        Map<Integer, Integer> offline = new HashMap<>();
        TierNetworkSnapshot.addLimit(offline, 512);
        TierNetworkSnapshot.addLimit(offline, 512);
        TierNetworkSnapshot.addLimit(offline, 4096);
        TierNetworkSnapshot.removeLimit(offline, 512);
        assertEquals(Map.of(512, 1, 4096, 1), offline);
        TierNetworkSnapshot.removeLimit(offline, 512);
        assertEquals(Map.of(4096, 1), offline);
        assertEquals(4096f, new TierNetworkSnapshot(UUID.randomUUID(), 10000, 1, offline).effectiveCapacity());
    }
}
