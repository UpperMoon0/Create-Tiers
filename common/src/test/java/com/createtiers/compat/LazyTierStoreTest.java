package com.createtiers.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LazyTierStoreTest {
    @Test
    void changingOnlyTheInactiveMiddleChunkInvalidatesTheWalk() {
        var partial = new LazyTierStore.Boundary(java.util.Set.of(1L), java.util.Set.of(2L));
        assertEquals(false, partial.changed(key -> key == 1L));
        assertEquals(true, partial.changed(key -> true));
        var full = new LazyTierStore.Boundary(java.util.Set.of(1L, 2L, 3L), java.util.Set.of());
        assertEquals(true, full.changed(key -> key != 2L));
        assertEquals(false, full.changed(key -> true));
    }

    @Test
    void savedSegmentsRoundTripWithoutActiveEntitiesOrRegisteredTiers() {
        var data = new LazyTierData();
        var root = new CompoundTag();
        var list = new ListTag();
        var segment = new CompoundTag();
        segment.putLong("Pos", new BlockPos(-513, -42, 8500).asLong());
        segment.putString("Source", "createadditionallogistics:red_flexible_shaft");
        segment.putString("Tier", "pack:removed_tier");
        list.add(segment);
        var broken = segment.copy();
        broken.remove("Pos");
        list.add(broken);
        root.put("Segments", list);
        data.readSegments(root);
        var saved = data.writeSegments(new CompoundTag()).getList("Segments", Tag.TAG_COMPOUND);
        assertEquals(1, saved.size());
        assertEquals(segment, saved.getCompound(0));
    }
}
