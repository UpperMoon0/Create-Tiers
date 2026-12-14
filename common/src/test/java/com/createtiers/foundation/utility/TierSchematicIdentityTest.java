package com.createtiers.foundation.utility;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class TierSchematicIdentityTest {
    @Test void canonicalNbtFingerprintIgnoresCompoundInsertionOrderButNotListOrder() {
        CompoundTag first = new CompoundTag();
        first.putString("item", "create:shaft");
        first.putInt("Count", 2);
        CompoundTag second = new CompoundTag();
        second.putInt("Count", 2);
        second.putString("item", "create:shaft");
        assertEquals(TierSchematicIdentity.fingerprint(first), TierSchematicIdentity.fingerprint(second));
        second.putInt("Count", 3);
        assertNotEquals(TierSchematicIdentity.fingerprint(first), TierSchematicIdentity.fingerprint(second));
        ListTag a = new ListTag(), b = new ListTag();
        a.add(first); a.add(second); b.add(second); b.add(first);
        assertNotEquals(TierSchematicIdentity.fingerprint(a), TierSchematicIdentity.fingerprint(b));
    }

    @Test void legacySavedDataMigratesDeterministicallyWithoutDroppingUnknownReceipts() {
        CompoundTag raw = new CompoundTag(), entry = new CompoundTag(), item = new CompoundTag();
        item.putString("id", "removed_mod:unknown_item");
        item.putInt("Count", 4);
        ListTag items = new ListTag();
        items.add(item);
        entry.putLong("Origin", 42L);
        entry.put("Items", items);
        ListTag entries = new ListTag();
        entries.add(entry);
        entries.add(entry.copy()); // equal-looking receipts remain distinct
        raw.put("Pending", entries);

        TierSchematicEscrow one = TierSchematicEscrow.load(raw);
        TierSchematicEscrow two = TierSchematicEscrow.load(raw);
        assertTrue(one.initialize("minecraft:overworld", (parent, entryId) -> {}));
        assertTrue(two.initialize("minecraft:overworld", (parent, entryId) -> {}));
        CompoundTag saved = one.save(new CompoundTag());
        assertEquals(saved, two.save(new CompoundTag()));
        assertTrue(saved.getList("Pending", Tag.TAG_COMPOUND).isEmpty());
        ListTag conflicts = saved.getList("Conflicts", Tag.TAG_COMPOUND);
        assertEquals(2, conflicts.size());
        assertNotEquals(conflicts.getCompound(0).getUUID("CreateTiersEscrowEntry"),
                conflicts.getCompound(1).getUUID("CreateTiersEscrowEntry"));
        CompoundTag retained = conflicts.getCompound(0).getList("Items", Tag.TAG_COMPOUND).getCompound(0);
        assertEquals("removed_mod:unknown_item", retained.getString("id"));
        assertEquals(4, retained.getInt("Count"));
        assertTrue(retained.hasUUID("CreateTiersReceipt"));
        TierSchematicEscrow reload = TierSchematicEscrow.load(saved);
        reload.initialize("minecraft:overworld", (parent, entryId) -> {});
        assertEquals(saved, reload.save(new CompoundTag()));
        TierSchematicEscrow anotherDimension = TierSchematicEscrow.load(raw);
        anotherDimension.initialize("minecraft:the_nether", (parent, entryId) -> {});
        assertNotEquals(saved, anotherDimension.save(new CompoundTag()));
    }

    @Test void existingTransactionGetsDistinctStableReceiptIdentityAcrossEntries() {
        UUID parent = UUID.randomUUID();
        CompoundTag raw = new CompoundTag(), entry = new CompoundTag(), item = new CompoundTag();
        entry.putUUID("CreateTiersTransaction", parent);
        item.putString("id", "create:shaft");
        ListTag items = new ListTag();
        items.add(item);
        entry.put("Items", items);
        ListTag entries = new ListTag();
        entries.add(entry);
        entries.add(entry.copy());
        raw.put("Pending", entries);
        TierSchematicEscrow escrow = TierSchematicEscrow.load(raw);
        escrow.initialize("minecraft:overworld", (parent, entryId) -> {});
        ListTag pending = escrow.save(new CompoundTag()).getList("Pending", Tag.TAG_COMPOUND);
        assertEquals(2, pending.size());
        assertEquals(parent, pending.getCompound(0).getUUID("CreateTiersTransaction"));
        assertEquals(parent, pending.getCompound(1).getUUID("CreateTiersTransaction"));
        assertNotEquals(pending.getCompound(0).getList("Items", Tag.TAG_COMPOUND).getCompound(0).getUUID("CreateTiersReceipt"),
                pending.getCompound(1).getList("Items", Tag.TAG_COMPOUND).getCompound(0).getUUID("CreateTiersReceipt"));
    }
}
