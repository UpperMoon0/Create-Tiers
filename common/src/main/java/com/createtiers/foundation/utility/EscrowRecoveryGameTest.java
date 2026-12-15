package com.createtiers.foundation.utility;

import net.minecraft.core.BlockPos;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

/** Native reentry probes, using isolated queues and the real journal and entity spawns. */
public final class EscrowRecoveryGameTest {
    private EscrowRecoveryGameTest() {}

    public static int livePayments(ServerLevel level) {
        return TierSchematicJournal.get(level).liveTickets();
    }

    private static CompoundTag flight(ServerLevel level, UUID id, int count) {
        var flight = new CompoundTag();
        flight.putUUID("CreateTiersTransaction", id);
        var payment = new ListTag();
        for (int i = 1; i <= count; i++)
            payment.add(TierSchematicRecovery.save(level, new ItemStack(Items.EMERALD, i)));
        flight.put("CreateTiersPayment", payment);
        return flight;
    }

    private static ListTag payment(CompoundTag entry) {
        return entry.getCompound("Flight").getList("CreateTiersPayment", Tag.TAG_COMPOUND);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void run(ServerLevel level, BlockPos origin) {
        reenter(level, origin, "refund-spawn", false);
        reenter(level, origin, "receipt-retirement", false);
        reenter(level, origin, "refund-spawn", true);
        reenter(level, origin, "receipt-retirement", true);
        staleAck(level, origin, false);
        staleAck(level, origin, true);
        completedReplay(level, origin);
        receiptCollision(level, origin, false);
        receiptCollision(level, origin, true);
        activeCollision(level, origin);
        retiredCollision(level, origin);
        singleReceiptHandoff(level, origin);
        attachedFirst(level, origin);
        unreadableDetached(level, origin);
        malformedSaved(level, origin, true);
        malformedSaved(level, origin, false);
        for (Resume action : Resume.values()) resumeSaved(level, origin, action);
        System.out.println("CT_REFUND_SET_PASS:retry-handoff-order-replay");
        System.out.println("CT_REFUND_RELOAD_PASS:malformed-retry-handoff-competitor");
        System.out.println("CT_ESCROW_OWNERSHIP_PASS:completion-and-live-collision");
        System.out.println("CT_ESCROW_REENTRY_PASS:spawn-retirement-queue-stale-ack");
    }

    public static void attached(ServerLevel level, BlockPos origin, LaunchedItem.ForBelt belt) {
        var journal = TierSchematicJournal.get(level);
        var original = belt.data;
        try {
            betweenBatches(level, origin, belt, false);
            malformedAttached(level, origin, belt);
            belt.data = original;
            for (int index : new int[]{0, 1, 16}) {
                blockedAttached(level, origin, belt, original, index, PaymentFault.DETACHED);
                blockedAttached(level, origin, belt, original, index, PaymentFault.UNKNOWN);
            }
            blockedAttached(level, origin, belt, original, 1, PaymentFault.MALFORMED);
            blockedAttached(level, origin, belt, original, 1, PaymentFault.MISSING);
            System.out.println("CT_REFUND_PREFLIGHT_PASS:detached-ownership-and-unreadable");
            for (int index : new int[]{0, 1, 16, -1, -2, -3}) {
                UUID parent = UUID.randomUUID();
                var data = original.copy();
                belt.data = data;
                data.putUUID("CreateTiersTransaction", parent);
                data.putBoolean("CreateTiersRecovering", true);
                data.putIntArray("CreateTiersOrigin", new int[]{origin.getX(), origin.getY(), origin.getZ()});
                var items = flight(level, parent, Math.max(2, index + 1)).getList("CreateTiersPayment", Tag.TAG_COMPOUND);
                data.put("CreateTiersPayment", items);
                TierSchematicEscrow.assignReceiptIds(items, parent);
                var first = items.getCompound(0).getUUID("CreateTiersReceipt");
                journal.admit(level, parent, origin, origin, "refund", "attached").durable().join();
                // Historical paid evidence need not still decode on this installation.
                if (index == -3) items.getCompound(0).putString("id", "review:removed_item");
                if (index == -1) {
                    items.getCompound(1).putUUID("CreateTiersReceipt", first);
                } else {
                    var receipt = items.getCompound(Math.max(0, index)).copy();
                    UUID paid = receipt.getUUID("CreateTiersReceipt");
                    receipt.remove("CreateTiersReceipt");
                    journal.delivered(parent, index <= -2 ? parent : UUID.randomUUID(), paid,
                            TierSchematicIdentity.fingerprint(receipt));
                }
                var before = items.copy();
                boolean complete = TierSchematicBelts.finishFlight(level, belt);
                if (index <= -2) {
                    check(complete && items.isEmpty() && level.getEntity(first) == null
                            && journal.delivered(before.getCompound(1).getUUID("CreateTiersReceipt")),
                            "Valid partial replay duplicated or lost a receipt");
                    journal.completeFlight(parent);
                } else {
                    check(!complete && journal.isAmbiguous(parent) && items.equals(before)
                            && level.getEntity(first) == null, "Disputed attached refund partially paid at " + index);
                    check(journal.acknowledge(parent, TierSchematicJournal.confirmation(journal.inspect(parent)), "test"),
                            "Cannot clear fixture conflict");
                }
            }
        } finally {
            belt.data = original;
        }
    }

    private static CompoundTag recovering(CompoundTag original, BlockPos origin, UUID parent, ListTag payment) {
        var data = original.copy();
        data.putUUID("CreateTiersTransaction", parent);
        data.putBoolean("CreateTiersRecovering", true);
        data.putIntArray("CreateTiersOrigin", new int[]{origin.getX(), origin.getY(), origin.getZ()});
        data.put("CreateTiersPayment", payment);
        return data;
    }

    public static void betweenBatches(ServerLevel level, BlockPos origin, LaunchedItem.ForBelt belt, boolean denied) {
        var original = belt.data;
        var escrow = TierSchematicEscrowData.get(level);
        var journal = TierSchematicJournal.get(level);
        UUID parent = UUID.randomUUID(), other = UUID.randomUUID();
        var items = flight(level, parent, denied ? 1 : 17).getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        TierSchematicEscrow.assignReceiptIds(items, parent);
        UUID shared = items.getCompound(items.size() - 1).getUUID("CreateTiersReceipt");
        journal.admit(level, parent, origin, origin, "refund", "pending batch").durable().join();
        try {
            belt.data = recovering(original, origin, parent, items);
            check(!TierSchematicBelts.finishFlight(level, belt) && items.size() == 1 && escrow.ownsReceipt(shared),
                    "Unpaid receipt lost ownership between calls");
            var before = items.copy();
            var detached = flight(level, other, 1);
            detached.getList("CreateTiersPayment", Tag.TAG_COMPOUND).getCompound(0).putUUID("CreateTiersReceipt", shared);
            journal.admit(level, other, origin, origin, "resume-escrow", "competitor").durable().join();
            escrow.holdFlight(level, origin, detached);
            TierSchematicEscrowData.tick(level);
            var conflict = escrow.inspectConflict(other);
            check(conflict != null && journal.isAmbiguous(parent) && !journal.delivered(shared)
                    && level.getEntity(shared) == null && !TierSchematicBelts.finishFlight(level, belt)
                    && before.equals(items), "Competing claim took an unpaid receipt");
            check(escrow.acknowledgeConflict(level, other, TierSchematicIdentity.fingerprint(conflict), "test")
                    && escrow.ownsReceipt(shared), "Acknowledging competitor dropped the original claim");
            check(journal.acknowledge(parent, TierSchematicJournal.confirmation(journal.inspect(parent)), "test"),
                    "Cannot resolve attached parent");
            TierSchematicEscrowData.tick(level);
            check(!escrow.ownsReceipt(shared), "Resolved reservation leaked");
            System.out.println("CT_REFUND_RESERVATION_PASS:" + (denied ? "refused" : "between-batches"));
        } finally {
            belt.data = original;
        }
    }

    private static ListTag invalidPayment() {
        var items = new ListTag();
        items.add(net.minecraft.nbt.StringTag.valueOf("unreadable"));
        return items;
    }

    private static void malformedAttached(ServerLevel level, BlockPos origin, LaunchedItem.ForBelt belt) {
        var journal = TierSchematicJournal.get(level);
        for (boolean invalid : new boolean[]{true, false}) {
            UUID parent = UUID.randomUUID();
            var payment = invalid ? invalidPayment() : new ListTag();
            belt.data = recovering(belt.data, origin, parent, payment);
            journal.admit(level, parent, origin, origin, "refund", "payment list").durable().join();
            boolean done = TierSchematicBelts.finishFlight(level, belt);
            check(done != invalid && journal.isAmbiguous(parent) == invalid
                    && (!invalid || invalidPayment().equals(belt.data.get("CreateTiersPayment"))),
                    "Wrong attached payment list classification");
            if (invalid) check(journal.acknowledge(parent, TierSchematicJournal.confirmation(journal.inspect(parent)),
                    "test"), "Cannot clear malformed fixture");
            else journal.completeFlight(parent);
        }
    }

    private static void malformedSaved(ServerLevel level, BlockPos origin, boolean belt) {
        UUID parent = UUID.randomUUID();
        var journal = TierSchematicJournal.get(level);
        var entry = new CompoundTag();
        entry.putLong("Origin", origin.asLong());
        entry.putUUID("CreateTiersTransaction", parent);
        entry.putUUID("CreateTiersEscrowEntry", parent);
        if (belt) {
            var data = flight(level, parent, 0);
            data.put("CreateTiersPayment", invalidPayment());
            entry.put("Flight", data);
        } else entry.put("Items", invalidPayment());
        var saved = new CompoundTag();
        var pending = new ListTag();
        pending.add(entry);
        saved.put("Pending", pending);
        var queue = TierSchematicEscrow.load(saved);
        queue.initialize(level);
        queue.tick(level, () -> {});
        var conflict = queue.inspectConflict(parent);
        check(conflict != null && journal.isAmbiguous(parent) && invalidPayment().equals(belt
                ? conflict.getCompound("Flight").get("CreateTiersPayment") : conflict.get("Items")),
                "Malformed saved list drained or lost its evidence");
        check(journal.acknowledge(parent, TierSchematicJournal.confirmation(journal.inspect(parent)), "test"),
                "Cannot clear malformed saved fixture");
    }

    private enum Resume {
        RETRY, DETACH, COMPETE, EXTRA, EXTRA_DETACH, MISSING, CHANGED, MOVED,
        RIVAL_FIRST, RIVAL_LAST, IDENTICAL, PAID, PAID_DETACH
    }

    private static void resumeSaved(ServerLevel level, BlockPos origin, Resume action) {
        var journal = TierSchematicJournal.get(level);
        UUID parent = UUID.randomUUID();
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        var data = flight(level, parent, 17);
        var original = data.getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        TierSchematicEscrow.assignReceiptIds(original, parent);
        var paid = original.getCompound(0).copy();
        journal.admit(level, parent, origin, origin, "refund", "reload").durable().join();
        check(!queue.refundAttached(level, origin, data, () -> {}, () -> {}), "Expected another batch");
        data = data.copy();
        UUID id = data.getList("CreateTiersPayment", Tag.TAG_COMPOUND).getCompound(0).getUUID("CreateTiersReceipt");
        var saved = queue.save(new CompoundTag());
        var reservations = saved.getList("AttachedReceipts", Tag.TAG_COMPOUND);
        check(reservations.size() == 1, "Expected one outstanding reservation");
        UUID rivalParent = UUID.randomUUID();
        boolean rivalRow = action == Resume.RIVAL_FIRST || action == Resume.RIVAL_LAST;
        if (rivalRow || action == Resume.IDENTICAL) {
            var duplicate = reservations.getCompound(0).copy();
            if (rivalRow) duplicate.putUUID("CreateTiersTransaction", rivalParent);
            reservations.add(action == Resume.RIVAL_FIRST ? 0 : 1, duplicate);
        }
        var restored = TierSchematicEscrow.load(saved);
        restored.initialize(level);
        check(restored.ownsReceipt(id), "Lost reservation on reload");
        var remaining = data.getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        UUID extra = UUID.randomUUID();
        if (action == Resume.EXTRA || action == Resume.EXTRA_DETACH) {
            var gold = TierSchematicRecovery.save(level, new ItemStack(Items.GOLD_INGOT, 3));
            gold.putUUID("CreateTiersReceipt", extra);
            remaining.add(gold);
        }
        if (action == Resume.MISSING) remaining.clear();
        if (action == Resume.CHANGED) remaining.getCompound(0).putString("id", "minecraft:gold_ingot");
        if (action == Resume.MOVED) origin = origin.above();
        if (rivalRow || action == Resume.EXTRA || action == Resume.EXTRA_DETACH || action == Resume.MISSING
                || action == Resume.CHANGED || action == Resume.MOVED) {
            var before = remaining.copy();
            if (action == Resume.EXTRA_DETACH) {
                data.putBoolean("CreateTiersDetached", true);
                restored.holdFlight(level, origin, data);
                restored.tick(level, () -> {});
                check(restored.inspectConflict(parent) != null, "Changed handoff lost its evidence");
            } else check(!restored.refundAttached(level, origin, data, () -> {}, () -> {}), "Unsafe retry " + action);
            check(journal.isAmbiguous(parent) && before.equals(remaining) && restored.ownsReceipt(id)
                    && !journal.delivered(id) && level.getEntity(id) == null
                    && !journal.delivered(extra) && level.getEntity(extra) == null, "Unsafe payment " + action);
            if (rivalRow) {
                check(restored.conflictsAt(origin) == 2 && journal.isAmbiguous(rivalParent),
                        "Saved row order selected a winner");
                check(journal.acknowledge(rivalParent, TierSchematicJournal.confirmation(journal.inspect(rivalParent)),
                        "test"), "Cannot clear rival");
            } else {
                check(reservations.equals(restored.save(new CompoundTag()).get("AttachedReceipts")),
                        "Rejected retry changed reservations");
            }
            check(journal.acknowledge(parent, TierSchematicJournal.confirmation(journal.inspect(parent)), "test"),
                    "Cannot clear blocked retry");
            return;
        }
        if (action == Resume.PAID || action == Resume.PAID_DETACH) remaining.add(0, paid);
        if (action == Resume.COMPETE) {
            UUID other = UUID.randomUUID();
            var rival = flight(level, other, 1);
            rival.getList("CreateTiersPayment", Tag.TAG_COMPOUND).getCompound(0).putUUID("CreateTiersReceipt", id);
            restored.holdFlight(level, origin, rival);
            restored.tick(level, () -> {});
            check(restored.inspectConflict(other) != null && journal.isAmbiguous(parent)
                    && !journal.delivered(id) && level.getEntity(id) == null, "Reload let a rival pay first");
            check(journal.acknowledge(parent, TierSchematicJournal.confirmation(journal.inspect(parent)), "test"),
                    "Cannot clear reloaded fixture");
            return;
        }
        if (action == Resume.DETACH || action == Resume.PAID_DETACH) {
            data.putBoolean("CreateTiersDetached", true);
            restored.holdFlight(level, origin, data);
            restored.tick(level, () -> {});
        } else {
            check(restored.refundAttached(level, origin, data, () -> {}, () -> {}), "Retry was blocked");
            journal.completeFlight(parent);
        }
        check(!restored.ownsReceipt(id) && journal.delivered(id) && !journal.isAmbiguous(parent),
                "Reloaded claim failed to retire");
    }

    private enum PaymentFault { DETACHED, UNKNOWN, MALFORMED, MISSING }

    private static void blockedAttached(ServerLevel level, BlockPos origin, LaunchedItem.ForBelt belt,
                                        CompoundTag original, int index, PaymentFault fault) {
        var journal = TierSchematicJournal.get(level);
        var escrow = TierSchematicEscrowData.get(level);
        UUID parent = UUID.randomUUID(), other = UUID.randomUUID();
        var items = flight(level, parent, Math.max(2, index + 1)).getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        belt.data = recovering(original, origin, parent, items);
        var item = items.getCompound(index);
        boolean queued = fault == PaymentFault.DETACHED;
        switch (fault) {
            case UNKNOWN -> item.putString("id", "review:unregistered");
            case MISSING -> item.remove("id");
            case MALFORMED -> {
                item.putString(item.contains("Count") ? "tag" : "components", "invalid");
            }
            case DETACHED -> { }
        }
        TierSchematicEscrow.assignReceiptIds(items, parent);
        UUID disputed = items.getCompound(index).getUUID("CreateTiersReceipt");
        if (queued) {
            var detached = flight(level, other, 1);
            detached.getList("CreateTiersPayment", Tag.TAG_COMPOUND).getCompound(0)
                    .putUUID("CreateTiersReceipt", disputed);
            journal.admit(level, other, origin, origin, "resume-escrow", "detached").durable().join();
            escrow.holdFlight(level, origin, detached);
            check(escrow.ownsReceipt(disputed), "Detached receipt was not indexed");
        }
        journal.admit(level, parent, origin, origin, "refund", "attached").durable().join();
        var before = items.copy();
        check(!TierSchematicBelts.finishFlight(level, belt), "Unsafe attached refund completed");
        TierSchematicEscrowData.tick(level);
        check(journal.isAmbiguous(parent) && journal.inspect(parent).evidence().contains(disputed.toString())
                && before.equals(items), "Disputed payment lost its evidence");
        for (Tag raw : before) {
            UUID id = ((CompoundTag) raw).getUUID("CreateTiersReceipt");
            check(!journal.delivered(id) && level.getEntity(id) == null, "Partial payout before invalid receipt");
        }
        if (queued) {
            var conflict = escrow.inspectConflict(other);
            check(conflict != null && escrow.details(other, conflict).contains(disputed.toString()),
                    "Detached owner did not retain the collision");
            check(escrow.acknowledgeConflict(level, other, TierSchematicIdentity.fingerprint(conflict), "test"),
                    "Cannot clear detached fixture");
        }
        check(journal.acknowledge(parent, TierSchematicJournal.confirmation(journal.inspect(parent)), "test"),
                "Cannot clear blocked payment fixture");
    }

    public static void removeDuringSpawn(ServerLevel level, BlockPos pos, LaunchedItem.ForBelt belt) {
        var journal = TierSchematicJournal.get(level);
        var payment = belt.data.getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        var first = payment.getCompound(0).getUUID("CreateTiersReceipt");
        journal.observeBoundaries((stage, id) -> {
            if ("refund-spawn".equals(stage) && level.getBlockEntity(pos) != null)
                check(level.destroyBlock(pos, true), "Failed to remove cannon during spawn");
        });
        try {
            check(belt.update(level), "Detached flight did not relinquish ownership");
        } finally {
            journal.observeBoundaries(null);
        }
        var queue = TierSchematicEscrowData.get(level);
        check(journal.delivered(first) && !queue.ownsReceipt(first) && queue.pendingAt(pos) == 1,
                "Transferred flight still owns the retired receipt");
        TierSchematicEscrowData.tick(level);
        check(queue.pendingAt(pos) == 0 && !queue.ownsReceipt(first), "Transferred flight failed to drain");
        System.out.println("CT_ATTACHED_REFUND_PASS:preflight-detach-retirement");
    }

    private static void reenter(ServerLevel level, BlockPos origin, String boundary, boolean sibling) {
        var journal = TierSchematicJournal.get(level);
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        UUID first = UUID.randomUUID(), disputed = sibling ? UUID.randomUUID() : first;
        UUID later = UUID.randomUUID();
        journal.admit(level, first, origin, origin, "resume-escrow", "reentry").durable().join();
        queue.holdFlight(level, origin, flight(level, first, 2));
        if (sibling) {
            queue.holdFlight(level, origin, flight(level, disputed, 1));
            journal.admit(level, later, origin, origin, "resume-escrow", "new work").durable().join();
        }
        int[] spawned = {0}, retired = {0};
        CompoundTag save = new CompoundTag();
        journal.observeBoundaries((stage, id) -> {
            if ("refund-spawn".equals(stage)) spawned[0]++;
            if ("receipt-retirement".equals(stage)) retired[0]++;
            if (!stage.equals(boundary) || !first.equals(id) || !save.isEmpty()) return;
            queue.holdFlight(level, origin, flight(level, disputed, 3));
            if (sibling && boundary.equals("receipt-retirement")) queue.holdFlight(level, origin, flight(level, later, 1));
            queue.save(save);
        });
        try {
            queue.tick(level, () -> {});
        } finally {
            journal.observeBoundaries(null);
        }
        check(spawned[0] == (sibling ? 2 : 1) && retired[0] == spawned[0], "Incorrect refund accounting");
        check(queue.pendingAt(origin) == (sibling && boundary.equals("receipt-retirement") ? 1 : 0), "New callback work ran in the old batch");
        check(queue.conflictsAt(origin) == 2, "Lost disputed variants");
        var original = queue.inspectConflict(disputed);
        check(payment(original).size() == 1, "Disputed remainder was paid");
        if (!sibling) {
            int atDispute = boundary.equals("refund-spawn") ? 2 : 1;
            check(payment(original.getCompound("CreateTiersDisputedSnapshot")).size() == atDispute,
                    "Original evidence changed after dispute");
            for (CompoundTag saved : java.util.List.of(save, queue.save(new CompoundTag()))) {
                var restored = TierSchematicEscrow.load(saved);
                restored.initialize(level);
                restored.tick(level, () -> {});
                restored.tick(level, () -> {});
                check(restored.conflictsAt(origin) == 2 && restored.pendingAt(origin) == 0,
                        "Reload reactivated disputed evidence");
            }
        }
    }

    private static void completedReplay(ServerLevel level, BlockPos origin) {
        var journal = TierSchematicJournal.get(level);
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        UUID id = UUID.randomUUID();
        journal.admit(level, id, origin, origin, "resume-escrow", "completion").durable().join();
        int[] spawned = {0};
        journal.observeBoundaries((stage, owner) -> {
            if ("refund-spawn".equals(stage)) spawned[0]++;
        });
        try {
            queue.holdFlight(level, origin, flight(level, id, 1));
            queue.tick(level, () -> {});
            check(spawned[0] == 1 && journal.escrowCompleted(id), "First refund did not complete");
            queue.holdFlight(level, origin, flight(level, id, 1));
            queue.tick(level, () -> {});
            check(queue.inspect(0, 5).isEmpty() && spawned[0] == 1, "Exact replay was not suppressed");
            queue.holdFlight(level, origin, flight(level, id, 3));
            for (int boot = 0; boot < 3; boot++) {
                queue.tick(level, () -> {});
                check(queue.conflictsAt(origin) == 1 && payment(queue.inspectConflict(id)).size() == 3
                        && spawned[0] == 1, "Changed completed claim lost or refunded");
                queue = TierSchematicEscrow.load(queue.save(new CompoundTag()));
                queue.initialize(level);
            }
        } finally {
            journal.observeBoundaries(null);
        }
    }

    private static void attachedFirst(ServerLevel level, BlockPos origin) {
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        var journal = TierSchematicJournal.get(level);
        UUID parent = UUID.randomUUID(), other = UUID.randomUUID();
        var payload = flight(level, parent, 2);
        var items = payload.getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        TierSchematicEscrow.assignReceiptIds(items, parent);
        UUID first = items.getCompound(0).getUUID("CreateTiersReceipt");
        UUID shared = items.getCompound(1).getUUID("CreateTiersReceipt");
        var detached = flight(level, other, 1);
        detached.getList("CreateTiersPayment", Tag.TAG_COMPOUND).getCompound(0)
                .putUUID("CreateTiersReceipt", shared);
        journal.admit(level, parent, origin, origin, "refund", "attached first").durable().join();
        journal.observeBoundaries((stage, id) -> {
            if (stage.equals("refund-spawn") && parent.equals(id)) queue.holdFlight(level, origin, detached);
        });
        try {
            check(!queue.refundAttached(level, origin, payload, () -> {}, () -> {}),
                    "Attached delivery ignored a reentrant claim");
        } finally {
            journal.observeBoundaries(null);
        }
        queue.tick(level, () -> {});
        check(journal.delivered(first) && items.size() == 1 && !journal.delivered(shared)
                && journal.isAmbiguous(parent) && queue.inspectConflict(other) != null,
                "Competing callback paid a disputed receipt or lost ownership evidence");
        check(journal.acknowledge(parent, TierSchematicJournal.confirmation(journal.inspect(parent)), "test"),
                "Cannot clear callback fixture");
    }

    private static void unreadableDetached(ServerLevel level, BlockPos origin) {
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        var journal = TierSchematicJournal.get(level);
        UUID parent = UUID.randomUUID();
        var payload = flight(level, parent, 2);
        var items = payload.getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        items.getCompound(1).remove("id");
        queue.holdFlight(level, origin, payload);
        var before = items.copy();
        journal.admit(level, parent, origin, origin, "resume-escrow", "invalid").durable().join();
        queue.tick(level, () -> {});
        check(journal.isAmbiguous(parent) && before.equals(items) && queue.pendingAt(origin) == 1
                && !journal.delivered(items.getCompound(0).getUUID("CreateTiersReceipt")),
                "Detached refund paid before validating missing item ID");
        check(journal.acknowledge(parent, TierSchematicJournal.confirmation(journal.inspect(parent)), "test"),
                "Cannot clear detached fixture");
    }

    private static void singleReceiptHandoff(ServerLevel level, BlockPos origin) {
        var journal = TierSchematicJournal.get(level);
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        UUID id = UUID.randomUUID();
        var data = flight(level, id, 1);
        var items = data.getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        TierSchematicEscrow.assignReceiptIds(items, id);
        var receipt = items.getCompound(0).getUUID("CreateTiersReceipt");
        journal.admit(level, id, origin, origin, "refund", "single").durable().join();
        journal.observeBoundaries((stage, parent) -> {
            if ("refund-spawn".equals(stage)) {
                data.putBoolean("CreateTiersDetached", true);
                queue.holdFlight(level, origin, data);
            }
        });
        try {
            // Exercise fallback cleanup even when the original caller does
            // not notify the queue before shortening the shared list.
            TierSchematicEscrow.deliver(level, origin, items, id, id, () -> {},
                    () -> !data.getBoolean("CreateTiersDetached"), ignored -> {});
        } finally {
            journal.observeBoundaries(null);
        }
        queue.tick(level, () -> {});
        check(journal.delivered(receipt) && items.isEmpty() && !queue.ownsReceipt(receipt)
                && queue.inspect(0, 1).isEmpty(), "Completed flight retained a stale receipt owner");
    }

    private static void retiredCollision(ServerLevel level, BlockPos origin) {
        var journal = TierSchematicJournal.get(level);
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        UUID parent = UUID.randomUUID(), receipt = UUID.randomUUID();
        var data = flight(level, parent, 2);
        var items = data.getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        var last = items.getCompound(1);
        journal.admit(level, parent, origin, origin, "resume-escrow", "retired").durable().join();
        journal.delivered(parent, UUID.randomUUID(), receipt, TierSchematicIdentity.fingerprint(last));
        last.putUUID("CreateTiersReceipt", receipt);
        queue.holdFlight(level, origin, data);
        queue.tick(level, () -> {});
        check(queue.conflictsAt(origin) == 1 && payment(queue.inspectConflict(parent)).size() == 2
                && !journal.delivered(items.getCompound(0).getUUID("CreateTiersReceipt")),
                "A later disputed receipt did not block the first payout");
    }

    private static void activeCollision(ServerLevel level, BlockPos origin) {
        var journal = TierSchematicJournal.get(level);
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        UUID first = UUID.randomUUID(), second = UUID.randomUUID(), shared = UUID.randomUUID();
        var active = flight(level, first, 2);
        var competing = flight(level, second, 1);
        active.getList("CreateTiersPayment", Tag.TAG_COMPOUND).getCompound(1).putUUID("CreateTiersReceipt", shared);
        competing.getList("CreateTiersPayment", Tag.TAG_COMPOUND).getCompound(0).putUUID("CreateTiersReceipt", shared);
        queue.holdFlight(level, origin, active);
        journal.admit(level, first, origin, origin, "resume-escrow", "callback").durable().join();
        journal.observeBoundaries((stage, owner) -> {
            if (!"refund-spawn".equals(stage)) return;
            queue.holdFlight(level, origin, active.copy());
            check(queue.conflictsAt(origin) == 0, "Exact reentrant copy caused a dispute");
            queue.holdFlight(level, origin, competing);
        });
        try {
            queue.tick(level, () -> {});
        } finally {
            journal.observeBoundaries(null);
        }
        check(queue.conflictsAt(origin) == 2 && !journal.delivered(shared)
                && payment(queue.inspectConflict(first)).size() == 1
                && payment(queue.inspectConflict(second)).size() == 1,
                "Active collision did not revoke both owners before next spawn");
    }

    private static void receiptCollision(ServerLevel level, BlockPos origin, boolean reverse) {
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        var journal = TierSchematicJournal.get(level);
        UUID receipt = UUID.randomUUID();
        for (var item : reverse ? java.util.List.of(Items.GOLD_INGOT, Items.EMERALD)
                : java.util.List.of(Items.EMERALD, Items.GOLD_INGOT)) {
            UUID id = UUID.randomUUID();
            journal.admit(level, id, origin, origin, "resume-escrow", "collision").durable().join();
            var data = flight(level, id, 0);
            var stack = TierSchematicRecovery.save(level, new ItemStack(item));
            stack.putUUID("CreateTiersReceipt", receipt);
            var list = new ListTag();
            list.add(stack);
            data.put("CreateTiersPayment", list);
            queue.holdFlight(level, origin, data);
            queue.holdFlight(level, origin, data.copy());
        }
        var restored = TierSchematicEscrow.load(queue.save(new CompoundTag()));
        restored.initialize(level);
        for (var candidate : java.util.List.of(queue, restored)) {
            candidate.tick(level, () -> {});
            for (var entry : candidate.entriesForInspection(0, 2))
                check(candidate.details(entry.entry(), entry.evidence()).contains("receipt=" + receipt),
                        "Live or reloaded conflict lacks its shared receipt ID");
            check(candidate.conflictsAt(origin) == 2 && candidate.pendingAt(origin) == 0
                    && !journal.delivered(receipt) && level.getEntity(receipt) == null,
                    "Competing live receipt paid before quarantine");
        }
    }

    private static void staleAck(ServerLevel level, BlockPos origin, boolean pending) {
        var queue = new TierSchematicEscrow();
        queue.initialize(level);
        UUID id = UUID.randomUUID();
        var claim = flight(level, id, 1);
        claim.put(TierSchematicBelts.CONFLICT, new CompoundTag());
        queue.holdFlight(level, origin, claim);
        TierSchematicJournal.get(level).admit(level, id, origin, origin, "resume-escrow", "ack").durable().join();
        queue.tick(level, () -> {});
        var saved = queue.save(new CompoundTag());
        String before = TierSchematicIdentity.fingerprint(queue.inspectConflict(id));
        check(queue.acknowledgeConflict(level, id, before, "test", () -> {}), "Initial acknowledgement failed");
        check(queue.acknowledgeConflict(level, id, before, "test", () -> {}), "Retry was not idempotent");
        var exact = TierSchematicEscrow.load(saved);
        exact.initialize(level);
        exact.tick(level, () -> {});
        check(exact.conflictsAt(origin) == 0, "Exact stale evidence was not pruned");
        var changed = saved.getList("Conflicts", Tag.TAG_COMPOUND).getCompound(0);
        changed.getCompound("Flight").put("CreateTiersPayment", flight(level, id, 3).get("CreateTiersPayment"));
        // Each bucket needs its own transaction. A fresh acknowledgement
        // from the other scenario would correctly suppress this exact copy.
        if (pending) {
            saved.put("Pending", saved.get("Conflicts"));
            saved.remove("Conflicts");
        }
        var restored = TierSchematicEscrow.load(saved);
        restored.initialize(level);
        restored.tick(level, () -> {});
        restored.tick(level, () -> {});
        check(restored.conflictsAt(origin) == 1 && payment(restored.inspectConflict(id)).size() == 3,
                "Old acknowledgement pruned different evidence");
        check(!restored.acknowledgeConflict(level, id, before, "test", () -> {}), "Stale retry succeeded");
        String current = TierSchematicIdentity.fingerprint(restored.inspectConflict(id));
        check(restored.acknowledgeConflict(level, id, current, "test", () -> {}), "Fresh inspection failed");
    }
}
