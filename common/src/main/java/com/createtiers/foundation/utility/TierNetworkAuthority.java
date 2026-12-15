package com.createtiers.foundation.utility;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.UUID;

/** Dimension-owned membership survives even when the first chunk to return predates a limiter. */
public abstract class TierNetworkAuthority extends SavedData {
    private final CompoundTag generations = new CompoundTag();
    // Create derives network IDs from motor positions. Once a managed
    // source is removed, its old members must reconnect through kinetics.
    private final CompoundTag sourceEpochs = new CompoundTag();
    private final CompoundTag constraints = new CompoundTag();

    protected void readAuthority(CompoundTag tag) {
        sourceEpochs.merge(tag.getCompound("SourceEpochs"));
        generations.merge(tag.getCompound("Generations"));
        constraints.merge(tag.getCompound("Constraints"));
    }

    protected CompoundTag writeAuthority(CompoundTag tag) {
        tag.put("SourceEpochs", sourceEpochs.copy());
        tag.put("Generations", generations.copy());
        tag.put("Constraints", constraints.copy());
        return tag;
    }

    public boolean matches(long id, UUID generation) {
        String key = Long.toString(id);
        return generations.hasUUID(key) && generations.getUUID(key).equals(generation);
    }

    public void record(long id, TierNetworkSnapshot snapshot, float stress) {
        String key = Long.toString(id);
        if (matches(id, snapshot.generation()) && constraints.contains(key)) {
            recordStress(id, snapshot.generation(), stress);
            return;
        }
        CompoundTag counts = new CompoundTag();
        snapshot.writeConstraints(counts);
        counts.putFloat("Stress", TierNetworkSnapshot.nonNegative(stress));
        constraints.put(key, counts);
        generations.putUUID(key, snapshot.generation());
        setDirty();
    }

    // Demand can change independently of generation and tier limits.
    public void recordStress(long id, UUID generation, float stress) {
        if (!matches(id, generation)) return;
        CompoundTag counts = constraints.getCompound(Long.toString(id));
        if (counts.isEmpty()) return;
        float demand = TierNetworkSnapshot.nonNegative(stress);
        if (counts.contains("Stress", Tag.TAG_FLOAT) && counts.getFloat("Stress") == demand) return;
        counts.putFloat("Stress", demand);
        setDirty();
    }

    public float stress(long id, float fallback) {
        CompoundTag counts = constraints.getCompound(Long.toString(id));
        float demand = counts.getFloat("Stress");
        return counts.contains("Stress", Tag.TAG_FLOAT) && Float.isFinite(demand) && demand >= 0
                ? demand : fallback;
    }

    public void invalidate(long id) {
        String key = Long.toString(id);
        if (!generations.hasUUID(key)) return;
        // A native-only save from before the first tier has no UUID to
        // reject. Keep a negative entry even if the last live member left.
        generations.putBoolean(key, false);
        constraints.remove(key);
        setDirty();
    }

    public UUID sourceEpoch(long id) {
        String key = Long.toString(id);
        return sourceEpochs.hasUUID(key) ? sourceEpochs.getUUID(key) : null;
    }

    public void retireSource(long id) {
        invalidate(id);
        sourceEpochs.putUUID(Long.toString(id), UUID.randomUUID());
        setDirty();
    }

    public boolean revoked(long id) {
        return generations.contains(Long.toString(id), Tag.TAG_BYTE);
    }

    // Native add (not addSilently) establishes a new source at a reused ID.
    // A new tiered generation also replaces the marker through record().
    public void newSource(long id) {
        if (!revoked(id)) return;
        generations.remove(Long.toString(id));
        setDirty();
    }

    public TierNetworkSnapshot seed(long id, TierNetworkSnapshot stored) {
        if (stored != null && matches(id, stored.generation())) return stored;
        // Reject offline power and retire the stale generation. Older dimension
        // saves have no separate counts, so preserve their known restrictions.
        CompoundTag counts = constraints.getCompound(Long.toString(id));
        var limits = TierNetworkSnapshot.readLimits(counts);
        if (limits == null && stored == null) return null;
        return new TierNetworkSnapshot(UUID.randomUUID(), 0,
                limits == null ? stored.size() : counts.getInt("Size"),
                limits == null ? stored.limits() : limits);
    }
}
