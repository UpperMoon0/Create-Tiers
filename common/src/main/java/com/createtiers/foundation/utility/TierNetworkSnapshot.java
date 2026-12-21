package com.createtiers.foundation.utility;

import com.createtiers.compat.LazyTierStore;
import com.createtiers.api.ITieredBlockEntity;
import com.createtiers.api.Tier;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Raw native capacity and unloaded tier constraints are independent of the effective cap. */
public record TierNetworkSnapshot(UUID generation, float rawCapacity, int size, Map<Integer, Integer> limits) {
    private static final String KEY = "CreateTiersNetwork";
    private static final int VERSION = 1;
    public static final int UNTIERED = -1;

    public TierNetworkSnapshot {
        limits = Map.copyOf(limits);
    }

    public record Member(float rawCapacity, int limit) {}

    public record Stored(long networkId, TierNetworkSnapshot snapshot, Member member, boolean borrowed, float savedRPM) {
        public Stored(long networkId, TierNetworkSnapshot snapshot, Member member) {
            this(networkId, snapshot, member, false, 0);
        }

        public Stored(long networkId, TierNetworkSnapshot snapshot, Member member, boolean borrowed) {
            this(networkId, snapshot, member, borrowed, 0);
        }
    }

    /** Drop borrowed rotation, retaining the network ID and debit for native addSilently. */
    public static void suspendRotation(KineticBlockEntity member) {
        member.setSpeed(0);
        member.source = null;
        member.updateSpeed = true;
    }

    public static float nonNegative(float value) {
        if (Float.isNaN(value) || value < 0) return 0;
        return Math.min(value, Float.MAX_VALUE);
    }

    public static int limitOf(KineticBlockEntity be) {
        if (!(be instanceof ITieredBlockEntity tiered)) return UNTIERED;
        Tier tier = tiered.getTier();
        int limit = tier == null ? UNTIERED : tier.getMaxSU();
        int rpm = tier == null ? Integer.MAX_VALUE : tier.getMaxRPM();
        if (be instanceof LazyTierStore.Endpoint endpoint && endpoint.createtiers$su() >= 0) {
            rpm = Math.min(rpm, endpoint.createtiers$rpm());
            limit = limit < 0 ? endpoint.createtiers$su() : Math.min(limit, endpoint.createtiers$su());
        }
        if (limit < 0) return UNTIERED;
        float speed = Math.abs(be.getTheoreticalSpeed());
        return !Float.isFinite(speed) || speed > rpm ? 0 : limit;
    }

    public static void addLimit(Map<Integer, Integer> counts, int limit) {
        if (limit >= 0) counts.merge(limit, 1, Integer::sum);
    }

    public static void removeLimit(Map<Integer, Integer> counts, int limit) {
        if (limit >= 0) counts.computeIfPresent(limit, (key, count) -> count == 1 ? null : count - 1);
    }

    public float tierLimit() {
        return limits.isEmpty() ? Float.MAX_VALUE
                : limits.keySet().stream().mapToInt(Integer::intValue).min().orElseThrow();
    }

    public float effectiveCapacity() {
        return Math.min(nonNegative(rawCapacity), tierLimit());
    }

    public static void write(CompoundTag outer, Stored stored) {
        if (stored == null || !outer.contains("Network", Tag.TAG_COMPOUND)
                || outer.getCompound("Network").getLong("Id") != stored.networkId()) return;
        TierNetworkSnapshot snapshot = stored.snapshot();
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", VERSION);
        tag.putLong("NetworkId", stored.networkId());
        tag.putUUID("Generation", snapshot.generation());
        tag.putFloat("RawCapacity", snapshot.rawCapacity());
        tag.putFloat("MemberCapacity", stored.member().rawCapacity());
        tag.putInt("MemberLimit", stored.member().limit());
        // Explicit false distinguishes ordinary zero-SU sources from ambiguous legacy saves.
        tag.putBoolean("BorrowedRotation", stored.borrowed());
        if (stored.borrowed()) {
            // A border chunk can save repeatedly before initialize consumes its
            // debit. Keep the receipt RPM isolated from Create's live Speed.
            if (stored.savedRPM() != 0) tag.putFloat("DebitRPM", stored.savedRPM());
        }
        snapshot.writeConstraints(tag);
        outer.put(KEY, tag);
    }

    void writeConstraints(CompoundTag tag) {
        tag.putInt("Size", size);
        ListTag counts = new ListTag();
        limits.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            CompoundTag value = new CompoundTag();
            value.putInt("Limit", entry.getKey());
            value.putInt("Count", entry.getValue());
            counts.add(value);
        });
        tag.put("Limits", counts);
    }

    public static Stored read(CompoundTag outer) {
        if (!outer.contains(KEY, Tag.TAG_COMPOUND) || !outer.contains("Network", Tag.TAG_COMPOUND)) return null;
        CompoundTag tag = outer.getCompound(KEY);
        if (tag.getInt("Version") != VERSION || !tag.hasUUID("Generation")
                || !tag.contains("NetworkId", Tag.TAG_LONG)
                || tag.getLong("NetworkId") != outer.getCompound("Network").getLong("Id")
                || !tag.contains("RawCapacity", Tag.TAG_FLOAT)
                || !tag.contains("MemberCapacity", Tag.TAG_FLOAT)
                || !tag.contains("MemberLimit", Tag.TAG_INT)) return null;
        float raw = tag.getFloat("RawCapacity");
        float member = tag.getFloat("MemberCapacity");
        int size = tag.getInt("Size"), ownLimit = tag.getInt("MemberLimit");
        if (size <= 0 || !Float.isFinite(raw) || raw < 0 || !Float.isFinite(member)
                || member < 0 || member > raw || ownLimit < UNTIERED) return null;
        Map<Integer, Integer> limits = readLimits(tag);
        if (limits == null || ownLimit >= 0 && !limits.containsKey(ownLimit)) return null;
        // Legacy shutdown could revoke both native and raw capacity before the
        // consumer saved, leaving only Speed and Source. Revalidate this ambiguous
        // receiver once, without suppressing independent generators or positive SU.
        float speed = outer.getFloat("Speed");
        boolean borrowed = tag.contains("BorrowedRotation", Tag.TAG_BYTE)
                ? tag.getBoolean("BorrowedRotation")
                : raw == 0 && Float.isFinite(speed) && speed != 0
                    && (outer.contains("Source") || outer.getFloat("DriveRPM") != 0);
        float debitRPM = tag.contains("DebitRPM", Tag.TAG_FLOAT) ? tag.getFloat("DebitRPM") : outer.getFloat("Speed");
        return new Stored(tag.getLong("NetworkId"),
                new TierNetworkSnapshot(tag.getUUID("Generation"), raw, size, limits),
                new Member(member, ownLimit), borrowed, borrowed && Float.isFinite(debitRPM) ? debitRPM : 0);
    }

    static Map<Integer, Integer> readLimits(CompoundTag tag) {
        int size = tag.getInt("Size");
        ListTag counts = tag.getList("Limits", Tag.TAG_COMPOUND);
        Map<Integer, Integer> limits = new HashMap<>();
        long total = 0;
        for (int i = 0; i < counts.size(); i++) {
            CompoundTag entry = counts.getCompound(i);
            int limit = entry.getInt("Limit"), count = entry.getInt("Count");
            if (limit < 0 || count <= 0 || (total += count) > size
                    || limits.putIfAbsent(limit, count) != null) return null;
        }
        return limits.isEmpty() ? null : limits;
    }
}
