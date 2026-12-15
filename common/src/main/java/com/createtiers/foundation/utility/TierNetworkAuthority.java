package com.createtiers.foundation.utility;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.UUID;

/** Dimension-owned membership survives even when the first chunk to return predates a limiter. */
public abstract class TierNetworkAuthority extends SavedData {
    private final CompoundTag generations = new CompoundTag();
    private final CompoundTag constraints = new CompoundTag();

    protected void readAuthority(CompoundTag tag) {
        generations.merge(tag.getCompound("Generations"));
        constraints.merge(tag.getCompound("Constraints"));
    }

    protected CompoundTag writeAuthority(CompoundTag tag) {
        tag.put("Generations", generations.copy());
        tag.put("Constraints", constraints.copy());
        return tag;
    }

    public boolean matches(long id, UUID generation) {
        String key = Long.toString(id);
        return generations.hasUUID(key) && generations.getUUID(key).equals(generation);
    }

    public void record(long id, TierNetworkSnapshot snapshot) {
        String key = Long.toString(id);
        if (matches(id, snapshot.generation()) && constraints.contains(key)) return;
        CompoundTag counts = new CompoundTag();
        snapshot.writeConstraints(counts);
        constraints.put(key, counts);
        generations.putUUID(key, snapshot.generation());
        setDirty();
    }

    public void invalidate(long id) {
        String key = Long.toString(id);
        if (!generations.contains(key)) return;
        generations.remove(key);
        constraints.remove(key);
        setDirty();
    }

    public TierNetworkSnapshot seed(long id, TierNetworkSnapshot stored) {
        if (matches(id, stored.generation())) return stored;
        // Reject offline power and retire the stale generation. Older dimension
        // saves have no separate counts, so preserve their known restrictions.
        CompoundTag counts = constraints.getCompound(Long.toString(id));
        var limits = TierNetworkSnapshot.readLimits(counts);
        return new TierNetworkSnapshot(UUID.randomUUID(), 0,
                limits == null ? stored.size() : counts.getInt("Size"),
                limits == null ? stored.limits() : limits);
    }
}
