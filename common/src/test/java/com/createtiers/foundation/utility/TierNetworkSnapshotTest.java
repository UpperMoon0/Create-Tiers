package com.createtiers.foundation.utility;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TierNetworkSnapshotTest {
    @Test
    void revocationSurvivesRestartUntilNewSourceOrAuthorization() {
        var data = new TierNetworkData();
        var snapshot = new TierNetworkSnapshot(UUID.randomUUID(), 8192, 3, Map.of(512, 1));
        data.record(42, snapshot, 32);
        data.retireSource(42);
        data.invalidate(42);
        var restored = new TierNetworkData();
        restored.readAuthority(data.writeAuthority(new CompoundTag()));
        assertTrue(restored.revoked(42));
        assertNull(restored.seed(42, null));
        assertEquals(0f, restored.seed(42, snapshot).rawCapacity());
        assertFalse(restored.revoked(43));
        var retired = data.sourceEpoch(42);
        assertNotNull(retired);
        restored.newSource(42);
        assertEquals(retired, restored.sourceEpoch(42));
        restored.retireSource(42);
        assertNotEquals(retired, restored.sourceEpoch(42));
        assertFalse(restored.revoked(42));
        assertFalse(restored.matches(42, snapshot.generation()));
        restored.record(42, snapshot, 32);
        restored.invalidate(42);
        restored.record(42, snapshot, 32);
        assertFalse(restored.revoked(42));
        assertEquals(snapshot, restored.seed(42, snapshot));
    }

    @Test
    void nativeOnlyMemberUsesCurrentConstraintsAndIndependentStress() {
        var data = new TierNetworkData();
        assertNull(data.seed(42, null));
        assertEquals(25f, data.stress(42, 25));
        var current = new TierNetworkSnapshot(UUID.randomUUID(), 8192, 3, Map.of(512, 1));
        data.record(42, current, 25);
        for (float demand : new float[]{128, 0}) {
            data.recordStress(42, current.generation(), demand);
            data.recordStress(42, UUID.randomUUID(), 999);
            var restored = new TierNetworkData();
            restored.readAuthority(data.writeAuthority(new CompoundTag()));
            var seed = restored.seed(42, null);
            assertEquals(0f, seed.rawCapacity());
            assertEquals(current.limits(), seed.limits());
            assertEquals(current.size(), seed.size());
            assertEquals(demand, restored.stress(42, 25));
            assertEquals(current, restored.seed(42, current));
        }
        data.invalidate(42);
        assertNull(data.seed(42, null));
        assertEquals(25f, data.stress(42, 25));
    }

    @Test
    void staleConsumerRestoresNewMembershipWithoutCreditingOfflineGeneration() {
        var stale = new TierNetworkSnapshot(UUID.randomUUID(), 8192, 2, Map.of(4096, 1));
        var current = new TierNetworkSnapshot(UUID.randomUUID(), 8192, 3, Map.of(4096, 1, 512, 1));
        var data = new TierNetworkData();
        data.record(42, stale, 0);
        data.record(42, current, 0);
        var restored = new TierNetworkData();
        restored.readAuthority(data.writeAuthority(new CompoundTag()));
        assertEquals(current, restored.seed(42, current));
        var seed = restored.seed(42, stale);
        assertEquals(0f, seed.rawCapacity());
        assertNotEquals(stale.generation(), seed.generation());
        assertEquals(3, seed.size());
        assertEquals(current.limits(), seed.limits());
        // Both original members return before the newly added limiter.
        var offline = new HashMap<>(seed.limits());
        TierNetworkSnapshot.removeLimit(offline, 4096);
        TierNetworkSnapshot.removeLimit(offline, TierNetworkSnapshot.UNTIERED);
        assertEquals(512f, new TierNetworkSnapshot(seed.generation(), 8192, seed.size(), offline).effectiveCapacity());
    }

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
    void borrowedRotationSurvivesConsumerFirstSaveAndLegacyDetection() {
        var snapshot = new TierNetworkSnapshot(UUID.randomUUID(), 0, 2, Map.of(512, 1));
        var member = new TierNetworkSnapshot.Member(0, -1);
        var outer = new CompoundTag();
        var network = new CompoundTag();
        network.putLong("Id", 42);
        outer.put("Network", network);
        // A suspended output may already have withdrawn all of its live capacity.
        var borrowed = new TierNetworkSnapshot.Stored(42, snapshot, member, true);
        TierNetworkSnapshot.write(outer, borrowed);
        assertEquals(borrowed, TierNetworkSnapshot.read(outer));
        TierNetworkSnapshot.write(outer, new TierNetworkSnapshot.Stored(42, snapshot, member));
        assertFalse(TierNetworkSnapshot.read(outer).borrowed());
        outer.putFloat("Speed", -32);
        outer.putLong("Source", 24);
        assertFalse(TierNetworkSnapshot.read(outer).borrowed()); // explicit zero-SU generator network
        var receipt = outer.getCompound("CreateTiersNetwork");
        receipt.remove("BorrowedRotation");
        outer.remove("Source");
        assertFalse(TierNetworkSnapshot.read(outer).borrowed()); // independent generator
        outer.putLong("Source", 24);
        receipt.putFloat("RawCapacity", 512);
        assertFalse(TierNetworkSnapshot.read(outer).borrowed());
        receipt.putFloat("RawCapacity", 0);
        network.putFloat("Capacity", 512);
        assertTrue(TierNetworkSnapshot.read(outer).borrowed());
        network.putFloat("Capacity", 0);
        assertTrue(TierNetworkSnapshot.read(outer).borrowed()); // legacy post-withdrawal save
        var pending = TierNetworkSnapshot.read(outer);
        assertEquals(-32, pending.savedRPM());
        outer.putFloat("Speed", 0);
        outer.remove("Source");
        network.putFloat("Capacity", 0);
        TierNetworkSnapshot.write(outer, pending);
        assertEquals(0, outer.getFloat("Speed"));
        assertEquals(pending, TierNetworkSnapshot.read(outer));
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
