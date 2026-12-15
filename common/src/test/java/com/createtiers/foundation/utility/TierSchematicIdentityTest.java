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

    private static CompoundTag reservation(UUID receipt, UUID parent) {
        var row = new CompoundTag();
        row.putUUID("CreateTiersReceipt", receipt);
        row.putUUID("CreateTiersTransaction", parent);
        row.putLong("Origin", 42L);
        row.putString("Fingerprint", "a".repeat(64));
        return row;
    }

    private static CompoundTag roundTripReservations(CompoundTag saved) {
        var queue = TierSchematicEscrow.load(saved);
        queue.initialize("minecraft:overworld", (owner, entry) -> {});
        return queue.save(new CompoundTag());
    }

    @Test void divergentReservationsPreserveEveryVariantRegardlessOfOrder() {
        UUID receipt = UUID.randomUUID();
        var original = reservation(receipt, UUID.randomUUID());
        for (String field : new String[]{"parent", "origin", "fingerprint", "missing-parent"}) {
            var rival = original.copy();
            switch (field) {
                case "parent" -> rival.putUUID("CreateTiersTransaction", UUID.randomUUID());
                case "origin" -> rival.putLong("Origin", 53L);
                case "fingerprint" -> rival.putString("Fingerprint", "b".repeat(64));
                case "missing-parent" -> rival.remove("CreateTiersTransaction");
            }
            CompoundTag first = null;
            for (boolean reverse : new boolean[]{false, true}) {
                var rows = new ListTag();
                rows.add(reverse ? rival : original);
                rows.add(reverse ? original : rival);
                rows.add(original.copy());
                var input = new CompoundTag();
                input.put("AttachedReceipts", rows);
                var saved = roundTripReservations(input);
                assertFalse(saved.contains("AttachedReceipts"));
                var conflicts = saved.getList("Conflicts", Tag.TAG_COMPOUND);
                assertEquals(2, conflicts.size());
                assertEquals(java.util.Set.of(original, rival), java.util.Set.of(
                        conflicts.getCompound(0).getCompound("CreateTiersReservationEvidence"),
                        conflicts.getCompound(1).getCompound("CreateTiersReservationEvidence")));
                assertEquals(saved, roundTripReservations(saved));
                if (first != null) assertEquals(first, saved);
                first = saved;
            }
        }
    }

    @Test void malformedReservationFieldsAreInspectableAndNeverActive() {
        for (String field : new String[]{"CreateTiersReceipt", "CreateTiersTransaction", "Origin", "Fingerprint"}) {
            for (boolean missing : new boolean[]{true, false}) {
                var row = reservation(UUID.randomUUID(), UUID.randomUUID());
                if (missing) row.remove(field);
                else row.putString(field, "invalid");
                var input = new CompoundTag();
                var rows = new ListTag();
                rows.add(row);
                input.put("AttachedReceipts", rows);
                var saved = roundTripReservations(input);
                assertFalse(saved.contains("AttachedReceipts"));
                assertEquals(row, saved.getList("Conflicts", Tag.TAG_COMPOUND).getCompound(0)
                        .getCompound("CreateTiersReservationEvidence"));
                assertEquals(saved, roundTripReservations(saved));
            }
        }
    }

    @Test void onlyGenuinelyEmptyPaymentListsCanDrainWithoutReceipts() {
        for (boolean belt : new boolean[]{true, false}) {
            for (boolean malformed : new boolean[]{true, false}) {
                UUID id = UUID.randomUUID();
                var entry = new CompoundTag();
                entry.putUUID("CreateTiersTransaction", id);
                entry.putUUID("CreateTiersEscrowEntry", id);
                var payment = new ListTag();
                if (malformed) payment.add(net.minecraft.nbt.StringTag.valueOf("unreadable"));
                if (belt) {
                    var flight = new CompoundTag();
                    flight.putUUID("CreateTiersTransaction", id);
                    flight.put("CreateTiersPayment", payment);
                    entry.put("Flight", flight);
                } else entry.put("Items", payment);
                var pending = new ListTag();
                pending.add(entry);
                var saved = new CompoundTag();
                saved.put("Pending", pending);
                for (int pass = 0; pass < 2; pass++) {
                    var queue = TierSchematicEscrow.load(saved);
                    queue.initialize("minecraft:overworld", (owner, entryId) -> {});
                    saved = queue.save(new CompoundTag());
                    assertEquals(malformed ? 0 : 1, saved.getList("Pending", Tag.TAG_COMPOUND).size());
                    var conflicts = saved.getList("Conflicts", Tag.TAG_COMPOUND);
                    assertEquals(malformed ? 1 : 0, conflicts.size());
                    if (malformed) {
                        var raw = conflicts.getCompound(0);
                        assertEquals(payment, belt ? raw.getCompound("Flight").get("CreateTiersPayment") : raw.get("Items"));
                        assertTrue(queue.details(id, raw).contains("Malformed refund payment"));
                    }
                }
            }
        }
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
        assertTrue(one.initialize("minecraft:overworld", (owner, entryId) -> {}));
        assertTrue(two.initialize("minecraft:overworld", (owner, entryId) -> {}));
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
        reload.initialize("minecraft:overworld", (owner, entryId) -> {});
        assertEquals(saved, reload.save(new CompoundTag()));
        TierSchematicEscrow anotherDimension = TierSchematicEscrow.load(raw);
        anotherDimension.initialize("minecraft:the_nether", (owner, entryId) -> {});
        assertNotEquals(saved, anotherDimension.save(new CompoundTag()));
    }

    @Test void disputedEvidenceCannotBecomePendingRegardlessOfOrderOrReload() {
        for (boolean swap : new boolean[]{false, true}) {
            for (boolean sameEntry : new boolean[]{false, true}) {
                UUID parent = UUID.randomUUID(), receipt = UUID.randomUUID();
                CompoundTag raw = new CompoundTag();
                for (boolean pending : new boolean[]{true, false}) {
                    CompoundTag entry = new CompoundTag(), item = new CompoundTag();
                    entry.putUUID("CreateTiersTransaction", parent);
                    entry.putUUID("CreateTiersEscrowEntry", sameEntry || pending ? parent : UUID.randomUUID());
                    item.putUUID("CreateTiersReceipt", sameEntry ? UUID.randomUUID() : receipt);
                    item.putString("id", pending == swap ? "create:shaft" : "minecraft:iron_ingot");
                    ListTag items = new ListTag(), bucket = new ListTag();
                    items.add(item);
                    entry.put("Items", items);
                    bucket.add(entry);
                    raw.put(pending ? "Pending" : "Conflicts", bucket);
                }
                for (int boot = 0; boot < 3; boot++) {
                    var escrow = TierSchematicEscrow.load(raw);
                    escrow.initialize("minecraft:overworld", (owner, entryId) -> assertEquals(parent, owner));
                    var saved = escrow.save(new CompoundTag());
                    assertTrue(saved.getList("Pending", Tag.TAG_COMPOUND).isEmpty());
                    var conflicts = saved.getList("Conflicts", Tag.TAG_COMPOUND);
                    assertEquals(2, conflicts.size());
                    assertNotEquals(conflicts.getCompound(0).getUUID("CreateTiersEscrowEntry"),
                            conflicts.getCompound(1).getUUID("CreateTiersEscrowEntry"));
                    assertTrue(saved.toString().contains("create:shaft"));
                    assertTrue(saved.toString().contains("minecraft:iron_ingot"));
                    if (boot > 0) assertEquals(raw, saved);
                    raw = saved;
                }
            }
        }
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
        escrow.initialize("minecraft:overworld", (owner, entryId) -> {});
        ListTag pending = escrow.save(new CompoundTag()).getList("Pending", Tag.TAG_COMPOUND);
        assertEquals(2, pending.size());
        assertEquals(parent, pending.getCompound(0).getUUID("CreateTiersTransaction"));
        assertEquals(parent, pending.getCompound(1).getUUID("CreateTiersTransaction"));
        assertNotEquals(pending.getCompound(0).getList("Items", Tag.TAG_COMPOUND).getCompound(0).getUUID("CreateTiersReceipt"),
                pending.getCompound(1).getList("Items", Tag.TAG_COMPOUND).getCompound(0).getUUID("CreateTiersReceipt"));
    }
}
