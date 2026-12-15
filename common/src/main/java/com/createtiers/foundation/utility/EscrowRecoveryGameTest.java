package com.createtiers.foundation.utility;

import net.minecraft.core.BlockPos;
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
        System.out.println("CT_ESCROW_OWNERSHIP_PASS:completion-and-live-collision");
        System.out.println("CT_ESCROW_REENTRY_PASS:spawn-retirement-queue-stale-ack");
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
