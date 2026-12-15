package com.createtiers.foundation.utility;

import com.createtiers.CreateTiers;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.Map;
import java.util.HashMap;

/** Dimension-owned recovery queue. No cannon or force-loaded chunk is required. */
final class TierSchematicEscrow {
    private static final int RECORDS_PER_TICK = 8;
    private static final int STACKS_PER_RECORD = 16;
    private final ArrayDeque<CompoundTag> entries = new ArrayDeque<>();
    private final List<CompoundTag> conflicts = new java.util.ArrayList<>();
    private CompoundTag active;
    private boolean initialized;
    private final Set<UUID> entryIds = new HashSet<>();
    private static final String ENTRY = "CreateTiersEscrowEntry";
    private static final String TRANSACTION = "CreateTiersTransaction";
    private static final String RECEIPT = "CreateTiersReceipt";
    private static final String LEGACY_REASON = "Legacy receipt predates durable payment admission; verify persisted ownership";
    private static final String CONFLICT_REASON = "CreateTiersRecoveryReason";

    // Never key a hash set by mutable NBT contents. Each owner is the
    // actual queued object, including active and quarantined records.
    private final Map<UUID, Set<CompoundTag>> receiptOwners = new HashMap<>();
    // Detachment shares a mutable flight tag with the attached caller. A
    // successful spawn may remove its receipt after this queue indexed it.
    private final Map<UUID, Set<UUID>> indexedReceipts = new HashMap<>();
    private final Map<UUID, UUID> collisions = new java.util.TreeMap<>();
    // The cannon owns the items. Persist only enough to recognize a retry
    // while its chunk is unloaded or before it has ticked after a restart.
    private record Attached(BlockPos origin, UUID parent, String fingerprint) {
        void dispute(ServerLevel level, UUID receipt) {
            TierSchematicJournal.get(level).conflict(level, parent, origin, origin,
                    "Conflicting receipt ownership " + receipt);
        }
    }
    private static final String RESERVATION = "CreateTiersReservationEvidence";
    private boolean normalizedReservations;
    private final Map<UUID, Attached> attached = new HashMap<>();
    private final Map<UUID, CompoundTag> delivering = new HashMap<>();
    private long lastAttachedPrune = -1;
    private final Map<UUID, String> originals = new HashMap<>();
    private long lastPruned = -1;

    private void dispute(CompoundTag prior) {
        if (entries.remove(prior)) {
            conflicts.add(prior);
            lastPruned = -1;
        }
        if (prior == active && !prior.contains(CONFLICT_REASON)) {
            prior.put("CreateTiersDisputedSnapshot", prior.copy());
            prior.putString(CONFLICT_REASON, "Disputed active escrow entry");
        }
    }

    private boolean claimReceipts(CompoundTag entry) {
        boolean disputed = false;
        for (Tag raw : receipts(entry)) {
            UUID id = ((CompoundTag) raw).getUUID(RECEIPT);
            if (attached.containsKey(id)) {
                collisions.putIfAbsent(entryId(entry), id);
                disputed = true;
            }
            var owners = receiptOwners.computeIfAbsent(id,
                    ignored -> java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
            if (!owners.isEmpty()) {
                disputed = true;
                collisions.putIfAbsent(entryId(entry), id);
                for (var prior : owners) {
                    collisions.putIfAbsent(entryId(prior), id);
                    dispute(prior);
                }
            }
            owners.add(entry);
            indexedReceipts.computeIfAbsent(entryId(entry), ignored -> new HashSet<>()).add(id);
        }
        return disputed;
    }

    private void releaseReceipt(CompoundTag entry, UUID receipt) {
        var indexed = indexedReceipts.get(entryId(entry));
        if (indexed != null) indexed.remove(receipt);
        var owners = receiptOwners.get(receipt);
        if (owners != null && owners.remove(entry) && owners.isEmpty()) receiptOwners.remove(receipt);
    }

    private void release(CompoundTag entry) {
        var indexed = indexedReceipts.remove(entryId(entry));
        if (indexed != null)
            for (UUID receipt : indexed) releaseReceipt(entry, receipt);
        collisions.remove(entryId(entry));
        originals.remove(entryId(entry));
        entryIds.remove(entryId(entry));
    }

    boolean refundAttached(ServerLevel level, BlockPos origin, CompoundTag payload, Runnable dirty, Runnable queueDirty) {
        UUID parent = transaction(payload);
        if (malformed(payload.get("CreateTiersPayment"))) {
            TierSchematicJournal.get(level).conflict(level, parent, origin, origin, INVALID_PAYMENT);
            return false;
        }
        if (delivering.putIfAbsent(parent, payload) != null) return false;
        try {
            pruneAttached(level, queueDirty);
            var payment = payload.getList("CreateTiersPayment", Tag.TAG_COMPOUND);
            if (assignReceiptIds(payment, parent)) dirty.run();
            var journal = TierSchematicJournal.get(level);
            if (journal.isAmbiguous(parent) || !matchesOutstanding(level, origin, parent, payment)) return false;
            Set<UUID> reserved = new HashSet<>();
            boolean disputed = false;
            for (Tag raw : payment) {
                UUID id = ((CompoundTag) raw).getUUID(RECEIPT);
                if (!reserved.add(id)) continue; // duplicate checked by deliveryProblem
                // A proven historical replay needs no new ownership reservation.
                // The delivery preflight still rejects a different owner or stack.
                if (journal.delivered(id) && !attached.containsKey(id) && !receiptOwners.containsKey(id)) continue;
                var claim = new Attached(origin.immutable(), parent, TierSchematicIdentity.fingerprint(raw));
                var other = attached.putIfAbsent(id, claim);
                if (other == null) queueDirty.run();
                else if (!other.equals(claim)) {
                    other.dispute(level, id);
                    claim.dispute(level, id);
                    disputed = true;
                }
                var owners = receiptOwners.get(id);
                if (owners == null) continue;
                for (var owner : owners) {
                    collisions.putIfAbsent(entryId(owner), id);
                    dispute(owner);
                }
                queueDirty.run();
                claim.dispute(level, id);
                disputed = true;
            }
            if (disputed) return false;
            return deliver(level, origin, payment, parent, parent, dirty,
                    () -> !payload.getBoolean("CreateTiersDetached"), id -> {
                        if (attached.remove(id) != null) queueDirty.run();
                        if (payload.getBoolean("CreateTiersDetached")) retireTransferred(payload, id);
                    });
        } finally {
            delivering.remove(parent);
        }
    }

    // Compare before either registering a retry or relinquishing ownership.
    // A replay may include a retired prefix only with exact journal proof.
    private boolean matchesOutstanding(ServerLevel level, BlockPos origin, UUID parent, ListTag payment) {
        var expected = new HashMap<UUID, Attached>();
        attached.forEach((id, claim) -> {
            if (claim.parent().equals(parent)) expected.put(id, claim);
        });
        if (expected.isEmpty()) return true;
        var journal = TierSchematicJournal.get(level);
        String problem = deliveryProblem(journal, parent, parent, payment);
        if (problem == null) {
            for (Tag raw : payment) {
                UUID id = ((CompoundTag) raw).getUUID(RECEIPT);
                var claim = expected.remove(id);
                if (claim == null && journal.delivered(id)) continue;
                if (claim == null || !claim.origin().equals(origin)
                        || !claim.fingerprint().equals(TierSchematicIdentity.fingerprint(raw))) {
                    problem = "Unreserved or changed refund receipt " + id;
                    break;
                }
            }
            if (problem == null && !expected.isEmpty())
                problem = "Missing reserved refund receipt " + expected.keySet().iterator().next();
        }
        if (problem == null) return true;
        journal.conflict(level, parent, origin, origin, problem);
        return false;
    }

    private void pruneAttached(ServerLevel level, Runnable dirty) {
        var journal = TierSchematicJournal.get(level);
        if (lastAttachedPrune == journal.acknowledgementCount()) return;
        lastAttachedPrune = journal.acknowledgementCount();
        if (attached.values().removeIf(claim -> journal.isDiscarded(claim.parent()))) dirty.run();
    }

    private void transfer(ServerLevel level, BlockPos origin, CompoundTag payload, UUID parent, ListTag payment) {
        // Only the actual mutable flight can transfer during a spawn callback.
        if (!payload.getBoolean("CreateTiersDetached")
                || delivering.getOrDefault(parent, payload) != payload) return;
        Set<UUID> ids = new HashSet<>();
        for (Tag raw : payment) {
            UUID id = ((CompoundTag) raw).getUUID(RECEIPT);
            ids.add(id);
            var claim = attached.get(id);
            if (claim != null && !claim.equals(new Attached(origin, parent, TierSchematicIdentity.fingerprint(raw))))
                return; // enqueue will quarantine the competing evidence
        }
        ids.forEach(attached::remove);
    }

    private void retireTransferred(CompoundTag payload, UUID receipt) {
        var owners = receiptOwners.get(receipt);
        if (owners == null) return;
        for (var entry : owners) {
            if (entry.get("Flight") == payload) {
                releaseReceipt(entry, receipt);
                return;
            }
        }
    }

    boolean ownsReceipt(UUID id) { return receiptOwners.containsKey(id) || attached.containsKey(id); }

    private static UUID entryId(CompoundTag entry) { return entry.getUUID(ENTRY); }

    private static final String INVALID_PAYMENT = "Malformed refund payment: expected a list of compounds";

    static boolean malformed(Tag raw) {
        return !(raw instanceof ListTag list) || !list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND;
    }

    private static boolean malformedEntry(CompoundTag entry) {
        return entry.contains("Flight", Tag.TAG_COMPOUND)
                ? malformed(entry.getCompound("Flight").get("CreateTiersPayment"))
                : malformed(entry.get("Items"));
    }

    static boolean assignReceiptIds(ListTag receipts, UUID owner) {
        if (malformed(receipts)) return false;
        boolean changed = false;
        for (int i = 0; i < receipts.size(); i++) {
            CompoundTag receipt = receipts.getCompound(i);
            if (receipt.hasUUID(RECEIPT)) continue;
            receipt.putUUID(RECEIPT, TierSchematicIdentity.scoped("receipt", owner.toString(),
                    Integer.toString(i), TierSchematicIdentity.fingerprint(receipt)));
            changed = true;
        }
        return changed;
    }

    private static ListTag receipts(CompoundTag entry) {
        if (entry.contains(RESERVATION)) {
            // Index a disputed UUID without inventing an item or editing the raw row.
            var list = new ListTag();
            var row = entry.getCompound(RESERVATION);
            if (row.hasUUID(RECEIPT)) list.add(row);
            return list;
        }
        if (entry.contains("Flight", Tag.TAG_COMPOUND))
            return entry.getCompound("Flight").getList("CreateTiersPayment", Tag.TAG_COMPOUND);
        return entry.getList("Items", Tag.TAG_COMPOUND);
    }

    private void enqueue(ServerLevel level, CompoundTag entry, boolean quarantine) {
        var journal = TierSchematicJournal.get(level);
        enqueue(entry, quarantine, journal::retainEscrow);
        for (Tag raw : receipts(entry)) {
            UUID id = ((CompoundTag) raw).getUUID(RECEIPT);
            var claim = attached.get(id);
            if (claim != null) claim.dispute(level, id);
        }
        reportMalformed(level, entry);
    }

    private static void reportMalformed(ServerLevel level, CompoundTag entry) {
        // A reason-only conflict is already quarantined. It has no payment
        // to validate and its entry ACK must not create a second parent hold.
        if (!entry.contains("Flight") && !entry.contains("Items")
                && !INVALID_PAYMENT.equals(entry.getString(CONFLICT_REASON))) return;
        if (!malformedEntry(entry)) return;
        BlockPos origin = BlockPos.of(entry.getLong("Origin"));
        var journal = TierSchematicJournal.get(level);
        if (!journal.acknowledgedEntry(level, entryId(entry), TierSchematicIdentity.fingerprint(entry)))
            journal.conflict(level, transaction(entry), origin, origin, INVALID_PAYMENT);
    }

    private void enqueue(CompoundTag entry, boolean quarantine,
            java.util.function.BiConsumer<UUID, UUID> retain) {
        if (malformedEntry(entry) || entry.contains(RESERVATION)) {
            if (!entry.contains(CONFLICT_REASON)) entry.putString(CONFLICT_REASON, INVALID_PAYMENT);
            quarantine = true;
        }
        if (!entryIds.add(entryId(entry))) {
            // A reentrant detach may hand us the very same flight again.
            // Preserve any divergent evidence instead of choosing a winner.
            UUID id = entryId(entry);
            CompoundTag prior = active != null && entryId(active).equals(id) ? active :
                    java.util.stream.Stream.concat(entries.stream(), conflicts.stream())
                            .filter(e -> entryId(e).equals(id)).findFirst().orElseThrow();
            boolean identical = prior.equals(entry);
            if (identical && !quarantine) return;
            dispute(prior);
            if (identical) return;
            entry.putUUID("CreateTiersOriginalEntry", id);
            entry.putUUID(ENTRY, TierSchematicIdentity.scoped("disputed-entry", id.toString(),
                    TierSchematicIdentity.fingerprint(entry)));
            enqueue(entry, true, retain);
            return;
        }
        retain.accept(transaction(entry), entryId(entry));
        boolean collision = claimReceipts(entry);
        if (quarantine || collision) {
            conflicts.add(entry);
            lastPruned = -1;
        } else entries.addLast(entry);
    }

    /**
     * Migrate every loaded record before processing any of them. The saved
     * list ordinal and canonical NBT hash are stable even if a crash precedes
     * the first SavedData write. Legacy receipts have no durable evidence of
     * extraction/refund ordering, so retain them for explicit reconciliation.
     */
    boolean initialize(ServerLevel level) {
        if (initialized) return false;
        var journal = TierSchematicJournal.get(level);
        boolean pruned = attached.values().removeIf(claim -> journal.isDiscarded(claim.parent()));
        boolean changed = initialize(level.dimension().location().toString(), journal::retainEscrow);
        for (var entry : conflicts) {
            if (entry.contains(RESERVATION)) {
                // Without a parent there is no transaction to suspend. Keep
                // the evidence and reserve any known receipt in escrow.
                if (!entry.getCompound(RESERVATION).hasUUID(TRANSACTION)) continue;
                var origin = BlockPos.of(entry.getLong("Origin"));
                if (!journal.acknowledgedEntry(level, entryId(entry), TierSchematicIdentity.fingerprint(entry)))
                    journal.conflict(level, transaction(entry), origin, origin, entry.getString(CONFLICT_REASON));
            } else reportMalformed(level, entry);
        }
        attached.forEach((id, claim) -> {
            if (receiptOwners.containsKey(id)) claim.dispute(level, id);
        });
        return changed || pruned;
    }

    boolean initialize(String dimension, java.util.function.BiConsumer<UUID, UUID> retain) {
        if (initialized) return false;
        initialized = true;
        int previousReasons = collisions.size();
        List<CompoundTag> pending = List.copyOf(entries);
        List<CompoundTag> blocked = List.copyOf(conflicts);
        var originallyBlocked = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<CompoundTag, Boolean>());
        originallyBlocked.addAll(blocked);
        entries.clear();
        conflicts.clear();
        // Classify the complete save before admitting any record. Each
        // divergent variant gets a stable, independently inspectable ID.
        var records = new java.util.LinkedHashMap<UUID, List<CompoundTag>>();
        var disputed = new HashSet<UUID>();
        var owners = new java.util.HashMap<UUID, UUID>();
        boolean changed = false;
        for (int bucket = 0; bucket < 2; bucket++) {
            List<CompoundTag> source = bucket == 0 ? pending : blocked;
            for (int i = 0; i < source.size(); i++) {
                CompoundTag entry = source.get(i);
                CompoundTag flight = entry.getCompound("Flight");
                String hash = null;
                boolean unknown = !entry.hasUUID(TRANSACTION) && !flight.hasUUID(TRANSACTION);
                if (!entry.hasUUID(ENTRY) || unknown) hash = TierSchematicIdentity.fingerprint(entry);
                if (!entry.hasUUID(ENTRY)) {
                    // The belt envelope and payload refer to the same unique
                    // flight. Item remainders may share a parent and need
                    // separate entry IDs.
                    UUID stable = entry.contains("Flight", Tag.TAG_COMPOUND)
                            && (entry.hasUUID(TRANSACTION) || flight.hasUUID(TRANSACTION))
                            ? (entry.hasUUID(TRANSACTION) ? entry.getUUID(TRANSACTION) : flight.getUUID(TRANSACTION))
                            : TierSchematicIdentity.scoped("legacy-escrow", dimension,
                                    Integer.toString(bucket), Integer.toString(i), hash);
                    entry.putUUID(ENTRY, stable);
                    changed = true;
                }
                if (!entry.hasUUID(TRANSACTION)) {
                    entry.putUUID(TRANSACTION, flight.hasUUID(TRANSACTION)
                            ? flight.getUUID(TRANSACTION) : entryId(entry));
                    changed = true;
                }
                boolean mismatched = flight.hasUUID(TRANSACTION)
                        && !flight.getUUID(TRANSACTION).equals(entry.getUUID(TRANSACTION));
                if (unknown || mismatched) {
                    entry.putString(CONFLICT_REASON, unknown ? LEGACY_REASON : "Conflicting flight/envelope transaction identities");
                    changed = true;
                }
                if (assignReceiptIds(receipts(entry), entryId(entry))) changed = true;
                if (malformedEntry(entry) && !entry.contains(CONFLICT_REASON)) {
                    entry.putString(CONFLICT_REASON, INVALID_PAYMENT);
                    changed = true;
                }
                boolean quarantine = malformedEntry(entry) || bucket == 1 || unknown || mismatched;
                UUID id = entryId(entry);
                var variants = records.computeIfAbsent(id, ignored -> new java.util.ArrayList<>());
                if (quarantine) disputed.add(id);
                if (quarantine && bucket == 0) changed = true;
                if (!variants.isEmpty()) changed = true;
                if (variants.contains(entry)) continue;
                if (!variants.isEmpty()) disputed.add(id);
                variants.add(entry);
                for (Tag raw : receipts(entry)) {
                    UUID receipt = ((CompoundTag) raw).getUUID(RECEIPT);
                    UUID other = owners.putIfAbsent(receipt, id);
                    if (other != null) {
                        disputed.add(other);
                        disputed.add(id);
                    }
                }
            }
        }
        for (var group : records.entrySet()) {
            UUID id = group.getKey();
            for (var entry : group.getValue()) {
                if (group.getValue().size() > 1) {
                    String fingerprint = TierSchematicIdentity.fingerprint(entry);
                    entry.putUUID("CreateTiersOriginalEntry", id);
                    entry.putUUID(ENTRY, TierSchematicIdentity.scoped("disputed-entry", id.toString(), fingerprint));
                }
                boolean blockedEntry = disputed.contains(id);
                if (blockedEntry && !originallyBlocked.contains(entry)) {
                    changed = true;
                }
                if (blockedEntry && !entry.contains(CONFLICT_REASON) && !originallyBlocked.contains(entry)) {
                    entry.putString(CONFLICT_REASON, "Conflicting escrow entry or receipt identity");
                }
                enqueue(entry, blockedEntry, retain);
            }
        }
        return changed || normalizedReservations || previousReasons != collisions.size();
    }

    void holdLegacyItems(ServerLevel level, BlockPos origin, ListTag raw) {
        String dimension = level.dimension().location().toString();
        if (raw.isEmpty()) return;
        UUID id = TierSchematicIdentity.scoped("legacy-cannon-receipts", dimension,
                Long.toString(origin.asLong()), TierSchematicIdentity.fingerprint(raw));
        CompoundTag entry = new CompoundTag();
        entry.putLong("Origin", origin.asLong());
        entry.putUUID(ENTRY, id);
        entry.putUUID(TRANSACTION, id);
        entry.putString(CONFLICT_REASON, LEGACY_REASON);
        ListTag items = raw.copy();
        assignReceiptIds(items, id);
        entry.put("Items", items);
        enqueue(level, entry, true);
    }

    static UUID transaction(CompoundTag tag) {
        if (!tag.hasUUID("CreateTiersTransaction"))
            tag.putUUID("CreateTiersTransaction", UUID.randomUUID());
        return tag.getUUID("CreateTiersTransaction");
    }

    void holdFlight(ServerLevel level, BlockPos origin, CompoundTag payload) {
        CompoundTag entry = new CompoundTag();
        entry.putLong("Origin", origin.asLong());
        // Share the payload until the current server-thread operation returns.
        // Removal can reenter placement/refund from a block or entity callback.
        entry.put("Flight", payload);
        UUID id = transaction(payload);
        entry.putUUID(TRANSACTION, id);
        entry.putUUID(ENTRY, id);
        pruneAttached(level, () -> {}); // holdFlight always marks SavedData dirty
        assignReceiptIds(receipts(entry), id);
        if (!malformedEntry(entry)) {
            if (!matchesOutstanding(level, origin, id, receipts(entry))) {
                entry.putString(CONFLICT_REASON, "Detached payment differs from reserved refund");
                enqueue(level, entry, true);
                return;
            }
            transfer(level, origin, payload, id, receipts(entry));
        }
        enqueue(level, entry, false);
    }

    void holdItems(ServerLevel level, BlockPos origin, List<ItemStack> stacks, UUID parent) {
        ListTag items = new ListTag();
        for (ItemStack stack : stacks)
            if (!stack.isEmpty()) items.add(TierSchematicRecovery.save(level, stack));
        if (items.isEmpty()) return;
        CompoundTag entry = new CompoundTag();
        entry.putLong("Origin", origin.asLong());
        entry.put("Items", items);
        UUID id = UUID.randomUUID();
        entry.putUUID(ENTRY, id);
        entry.putUUID(TRANSACTION, parent == null ? id : parent);
        assignReceiptIds(items, id);
        enqueue(level, entry, false);
    }

    void tick(ServerLevel level, Runnable dirty) {
        // Rotate pending entries fairly: an unloaded destination or canceled
        // entity spawn must not block recovery at unrelated positions.
        pruneAttached(level, dirty);
        if (active != null || entries.isEmpty() && conflicts.isEmpty()) return;
        pruneAcknowledged(level, dirty);
        // Callbacks can quarantine another queued entry or append new work.
        // Only process the original bounded prefix, once per object.
        for (CompoundTag entry : entries.stream().limit(RECORDS_PER_TICK).toList()) {
            if (entries.peekFirst() != entry) continue;
            entries.removeFirst();
            active = entry;
            BlockPos origin = BlockPos.of(entry.getLong("Origin"));
            boolean complete = false;
            boolean acknowledged = false;
            try {
                UUID id = transaction(entry);
                var journal = TierSchematicJournal.get(level);
                if (journal.hasEntryAcknowledgement(entryId(entry))) {
                    acknowledged = journal.acknowledgedEntry(level, entryId(entry), TierSchematicIdentity.fingerprint(entry));
                    if (!acknowledged && !entry.contains(CONFLICT_REASON))
                        entry.putString(CONFLICT_REASON, "Entry acknowledgement does not match this evidence or dimension");
                    complete = true;
                    continue;
                }
                if (entry.contains(CONFLICT_REASON)) continue;
                if (journal.escrowCompleted(entryId(entry))) {
                    if (!journal.matchesCompletion(level.dimension().location().toString(), id, entryId(entry),
                            TierSchematicIdentity.fingerprint(entry)))
                        entry.putString(CONFLICT_REASON, "Completed escrow identity with changed or unverifiable evidence");
                    else acknowledged = true;
                    complete = true;
                    continue;
                }
                if (journal.isDiscarded(id)) {
                    complete = true;
                    continue;
                }
                if (malformedEntry(entry)) {
                    entry.putString(CONFLICT_REASON, INVALID_PAYMENT);
                    reportMalformed(level, entry);
                    continue;
                }
                if (journal.isAmbiguous(id) || journal.blockedAt(level, origin)) {
                    // Retain the complete receipt until an operator reconciles it.
                    continue;
                }
                if (!journal.isAdmitted(id) && !journal.admit(level, id, origin, origin, "resume-escrow", entry.toString()).ready())
                    continue;
                // Capture once, before the first rollback or receipt removal.
                if (!originals.containsKey(entryId(entry))) {
                    String problem = deliveryProblem(journal, id, entryId(entry), receipts(entry));
                    if (problem != null) {
                        entry.putString(CONFLICT_REASON, problem);
                        continue;
                    }
                    originals.put(entryId(entry), TierSchematicIdentity.fingerprint(entry));
                }
                Consumer<UUID> retire = receipt -> releaseReceipt(entry, receipt);
                if (entry.contains("Flight", Tag.TAG_COMPOUND))
                    entry.getCompound("Flight").putUUID("CreateTiersTransaction", id);
                BooleanSupplier owned = () -> !entry.contains(CONFLICT_REASON)
                        && !journal.isAmbiguous(id) && !journal.isDiscarded(id)
                        && !journal.blockedAt(level, origin);
                complete = entry.contains("Flight", Tag.TAG_COMPOUND)
                        ? TierSchematicBelts.recoverDetached(level, origin, entry.getCompound("Flight"), entryId(entry), dirty, owned, retire)
                        : entry.contains("Items", Tag.TAG_LIST)
                            && deliver(level, origin, entry.getList("Items", Tag.TAG_COMPOUND), id, entryId(entry), dirty, owned, retire);
            } catch (RuntimeException failure) {
                entry.putString(CONFLICT_REASON, "Native recovery threw: " + failure);
                TierSchematicJournal.get(level).conflict(level, transaction(entry), origin, origin,
                        entry.getString(CONFLICT_REASON));
                complete = true;
            } finally {
                if (complete || entry.contains(CONFLICT_REASON)) {
                    CompoundTag flight = entry.getCompound("Flight");
                    if (!acknowledged && (flight.contains(TierSchematicBelts.CONFLICT, Tag.TAG_COMPOUND)
                            || entry.contains(CONFLICT_REASON))) {
                        originals.remove(entryId(entry));
                        conflicts.add(entry);
                        lastPruned = -1;
                        CompoundTag detail = flight.getCompound(TierSchematicBelts.CONFLICT);
                        CreateTiers.LOGGER.warn("Schematic recovery conflict at {} (cannon {}): {}. "
                                        + "Payment retained in createtiers_schematic_recovery Conflicts; no automatic refund.",
                                detail.isEmpty() ? origin : BlockPos.of(detail.getLong("Position")), origin,
                                detail.isEmpty() ? entry.getString(CONFLICT_REASON) : detail.getString("Reason"));
                    } else {
                        UUID parent = transaction(entry);
                        var journal = TierSchematicJournal.get(level);
                        if (!acknowledged && originals.containsKey(entryId(entry))) {
                            journal.recordCompletion(level.dimension().location().toString(), parent, entryId(entry),
                                    originals.get(entryId(entry)));
                            if (entry.contains("Flight", Tag.TAG_COMPOUND)) journal.completeFlight(parent);
                        }
                        journal.finishEscrow(parent, entryId(entry));
                        release(entry);
                    }
                    dirty.run();
                } else entries.addLast(entry);
                active = null;
            }
        }
    }

    // Validate the entire payment, including receipts beyond the spawn
    // budget. A conflict late in the list must prevent the first mutation.
    private static String deliveryProblem(TierSchematicJournal journal, UUID parent, UUID owner, ListTag payment) {
        Set<UUID> seen = new HashSet<>();
        for (Tag raw : payment) {
            var receipt = (CompoundTag) raw;
            UUID id = receipt.getUUID(RECEIPT);
            if (!seen.add(id)) return "Duplicate refund receipt " + id;
            if (!journal.delivered(id)) continue;
            var stack = receipt.copy();
            stack.remove(RECEIPT);
            if (!journal.matchesDelivery(parent, owner, id, stack)) return "Disputed refund receipt " + id;
        }
        return null;
    }

    static boolean deliver(ServerLevel level, BlockPos origin, ListTag receipts, UUID parent, UUID owner, Runnable dirty,
                           BooleanSupplier owned, Consumer<UUID> retire) {
        var journal = TierSchematicJournal.get(level);
        if (!owned.getAsBoolean()) return false;
        if (journal.isDiscarded(parent)) return true;
        if (journal.isAmbiguous(parent) || journal.blockedAt(level, origin)) return false;
        if (!journal.isAdmitted(parent) && !journal.admit(level, parent, origin, origin, "refund", receipts.toString()).ready()) return false;
        if (malformed(receipts)) {
            journal.conflict(level, parent, origin, origin, INVALID_PAYMENT);
            return false;
        }
        if (receipts.isEmpty()) return true;
        if (!level.isLoaded(origin)) return false;
        if (assignReceiptIds(receipts, parent)) dirty.run();
        String problem = deliveryProblem(journal, parent, owner, receipts);
        if (problem != null) {
            journal.conflict(level, parent, origin, origin, problem);
            return false;
        }
        // Validate even the unpaid receipts beyond this tick's spawn budget.
        // Never decode historical payments that already match the journal.
        // Only keep decoded stacks for this batch, and leave raw evidence intact.
        int attempts = Math.min(receipts.size(), STACKS_PER_RECORD);
        ItemStack[] decoded = new ItemStack[attempts];
        CompoundTag[] checked = new CompoundTag[attempts];
        for (int i = 0; i < receipts.size(); i++) {
            CompoundTag raw = receipts.getCompound(i);
            UUID id = raw.getUUID(RECEIPT);
            if (i < attempts) checked[i] = raw.copy();
            if (journal.delivered(id)) continue;
            CompoundTag copy = raw.copy();
            copy.remove(RECEIPT);
            ItemStack stack;
            try {
                // Native readers can silently drop a malformed item data container.
                if ((copy.contains("tag") && !copy.contains("tag", Tag.TAG_COMPOUND))
                        || (copy.contains("components") && !copy.contains("components", Tag.TAG_COMPOUND))) {
                    journal.conflict(level, parent, origin, origin, "Malformed refund receipt " + id);
                    return false;
                }
                stack = TierSchematicRecovery.read(level, copy);
            } catch (RuntimeException invalid) {
                journal.conflict(level, parent, origin, origin, "Invalid refund receipt " + id);
                return false;
            }
            if (stack.isEmpty()) {
                journal.conflict(level, parent, origin, origin, "Undecodable refund receipt " + id);
                return false;
            }
            if (i < attempts) decoded[i] = stack;
        }
        for (int i = 0; i < attempts; i++) {
            if (!owned.getAsBoolean() || journal.isAmbiguous(parent) || journal.isDiscarded(parent)
                    || journal.blockedAt(level, origin)) return false;
            CompoundTag receipt = receipts.getCompound(0);
            if (!receipt.equals(checked[i])) {
                journal.conflict(level, parent, origin, origin, "Receipt changed after validation " + checked[i].getUUID(RECEIPT));
                return false;
            }
            UUID receiptId = receipt.getUUID("CreateTiersReceipt");
            CompoundTag stackTag = receipt.copy();
            stackTag.remove(RECEIPT);
            if (journal.delivered(receiptId)) {
                if (!journal.matchesDelivery(parent, owner, receiptId, stackTag)) {
                    journal.conflict(level, parent, origin, origin, "Disputed refund receipt " + receiptId);
                    return false;
                }
                receipts.remove(0);
                retire.accept(receiptId);
                dirty.run();
                continue;
            }
            ItemStack stack = decoded[i];
            if (stack == null) return false;
            ItemEntity item = new ItemEntity(level, origin.getX() + .5, origin.getY() + 1.1,
                    origin.getZ() + .5, stack);
            item.setUUID(receiptId);
            item.setDefaultPickUpDelay();
            if (!owned.getAsBoolean() || !level.addFreshEntity(item)) return false;
            // Always account for a successful spawn, even when a callback
            // revokes ownership. The next receipt requires a fresh check.
            journal.boundary("refund-spawn", parent);
            journal.delivered(parent, owner, receiptId, TierSchematicIdentity.fingerprint(stackTag));
            receipts.remove(0);
            retire.accept(receiptId);
            dirty.run();
            journal.boundary("receipt-retirement", parent);
        }
        return receipts.isEmpty();
    }

    CompoundTag save(CompoundTag output) {
        ListTag list = new ListTag();
        ListTag blocked = new ListTag();
        if (active != null) {
            if (active.contains(CONFLICT_REASON)) blocked.add(active.copy());
            else list.add(active.copy());
        }
        for (CompoundTag entry : entries) list.add(entry.copy());
        output.put("Pending", list);
        ListTag reservations = new ListTag();
        attached.forEach((id, claim) -> {
            var tag = new CompoundTag();
            tag.putUUID(RECEIPT, id);
            tag.putUUID(TRANSACTION, claim.parent());
            tag.putLong("Origin", claim.origin().asLong());
            tag.putString("Fingerprint", claim.fingerprint());
            reservations.add(tag);
        });
        if (reservations.isEmpty()) output.remove("AttachedReceipts");
        else output.put("AttachedReceipts", reservations);
        for (CompoundTag entry : conflicts) blocked.add(entry.copy());
        output.put("Conflicts", blocked);
        // Keep diagnostics outside the fingerprinted evidence, including
        // when rebuilding a legacy collision on first load.
        ListTag reasons = new ListTag();
        collisions.forEach((entry, receipt) -> {
            var detail = new CompoundTag();
            detail.putUUID(ENTRY, entry);
            detail.putUUID(RECEIPT, receipt);
            reasons.add(detail);
        });
        if (!reasons.isEmpty()) output.put("ReceiptCollisions", reasons);
        return output;
    }

    private void loadReservations(Tag saved) {
        if (saved == null) return;
        if (malformed(saved)) {
            quarantineReservation(saved, "Malformed attached reservation list");
            return;
        }
        // Classify every distinct row first. No input order can select a winner.
        var rows = new java.util.TreeMap<String, CompoundTag>();
        var seen = new HashSet<UUID>();
        var divergent = new HashSet<UUID>();
        for (Tag raw : (ListTag) saved) {
            var row = (CompoundTag) raw;
            if (rows.putIfAbsent(TierSchematicIdentity.fingerprint(row), row) != null) {
                normalizedReservations = true;
                continue;
            }
            if (row.hasUUID(RECEIPT) && !seen.add(row.getUUID(RECEIPT))) divergent.add(row.getUUID(RECEIPT));
        }
        for (var row : rows.values()) {
            if (!row.hasUUID(RECEIPT) || !row.hasUUID(TRANSACTION) || !row.contains("Origin", Tag.TAG_LONG)
                    || !row.getString("Fingerprint").matches("[0-9a-f]{64}")) {
                quarantineReservation(row, "Malformed attached reservation");
                continue;
            }
            UUID id = row.getUUID(RECEIPT);
            if (divergent.contains(id)) {
                quarantineReservation(row, "Conflicting attached reservation");
                continue;
            }
            attached.put(id, new Attached(BlockPos.of(row.getLong("Origin")),
                    row.getUUID(TRANSACTION), row.getString("Fingerprint")));
        }
    }

    private void quarantineReservation(Tag raw, String reason) {
        normalizedReservations = true;
        UUID id = TierSchematicIdentity.scoped("reservation-conflict", TierSchematicIdentity.fingerprint(raw));
        var row = raw instanceof CompoundTag compound ? compound : new CompoundTag();
        var entry = new CompoundTag();
        entry.putUUID(ENTRY, id);
        entry.putUUID(TRANSACTION, row.hasUUID(TRANSACTION) ? row.getUUID(TRANSACTION) : id);
        entry.putLong("Origin", row.getLong("Origin"));
        entry.put(RESERVATION, raw.copy());
        entry.putString(CONFLICT_REASON, row.hasUUID(RECEIPT) ? reason + " " + row.getUUID(RECEIPT) : reason);
        conflicts.add(entry);
    }

    static TierSchematicEscrow load(CompoundTag tag) {
        TierSchematicEscrow recovery = new TierSchematicEscrow();
        recovery.loadReservations(tag.get("AttachedReceipts"));
        ListTag list = tag.getList("Pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i).copy();
            recovery.entries.addLast(entry);
        }
        ListTag blocked = tag.getList("Conflicts", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocked.size(); i++) {
            CompoundTag entry = blocked.getCompound(i).copy();
            recovery.conflicts.add(entry);
        }
        for (Tag raw : tag.getList("ReceiptCollisions", Tag.TAG_COMPOUND)) {
            CompoundTag reason = (CompoundTag) raw;
            if (reason.hasUUID(ENTRY) && reason.hasUUID(RECEIPT))
                recovery.collisions.put(reason.getUUID(ENTRY), reason.getUUID(RECEIPT));
        }
        return recovery;
    }

    String details(UUID id, CompoundTag evidence) {
        var items = receipts(evidence);
        UUID collision = collisions.get(id);
        String reason = collision != null ? "Conflicting receipt ownership receipt=" + collision
                : evidence.getString(CONFLICT_REASON);
        if (reason.isEmpty()) reason = evidence.getCompound("Flight").getCompound(TierSchematicBelts.CONFLICT)
                .getString("Reason");
        String item = items.isEmpty() ? "none" : items.getCompound(0).getString("id");
        if (item.length() > 160 || !item.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) item = items.isEmpty() ? "none" : "unknown";
        return "origin=" + BlockPos.of(evidence.getLong("Origin")).toShortString()
                + " receipts=" + items.size() + " firstItem=" + item
                + (reason.isEmpty() ? "" : " reason=" + reason.substring(0, Math.min(256, reason.length()))
                        .replace('\n', ' ').replace('\r', ' '));
    }

    record EntryView(UUID entry, UUID parent, boolean quarantined, CompoundTag evidence) {
        String summary() {
            return "entry=" + entry + " parent=" + parent + " state="
                    + (quarantined ? "QUARANTINED" : "PENDING");
        }
    }

    private static EntryView view(CompoundTag entry, boolean quarantined) {
        return new EntryView(entryId(entry), transaction(entry), quarantined, entry.copy());
    }

    List<EntryView> entriesForInspection(int page, int size) {
        if (page < 0 || size <= 0) return List.of();
        long skip = (long) page * size;
        int pending = entries.size();
        return java.util.stream.Stream.concat(
                entries.stream().skip(skip).limit(size).map(entry -> view(entry, false)),
                conflicts.stream().skip(Math.max(0, skip - pending)).limit(size).map(entry -> view(entry, true)))
                .limit(size).toList();
    }

    List<CompoundTag> inspect(int page, int size) {
        return entriesForInspection(page, size).stream().map(EntryView::evidence).toList();
    }

    CompoundTag inspectConflict(UUID id) {
        for (CompoundTag entry : conflicts)
            if (entryId(entry).equals(id)) return entry.copy();
        return null;
    }

    boolean acknowledgeConflict(ServerLevel level, UUID id, String fingerprint, String operator, Runnable dirty) {
        TierSchematicJournal journal = TierSchematicJournal.get(level);
        for (var iterator = conflicts.iterator(); iterator.hasNext();) {
            CompoundTag entry = iterator.next();
            if (!entryId(entry).equals(id)) continue;
            if (!TierSchematicIdentity.fingerprint(entry).equals(fingerprint)) return false;
            BlockPos origin = BlockPos.of(entry.getLong("Origin"));
            // Persist a tombstone for this exact entry, not all remainders
            // that happen to share its parent shot.
            if (!journal.acknowledgeEscrow(level, id, origin, fingerprint, operator)) return false;
            iterator.remove();
            journal.finishEscrow(transaction(entry), id);
            release(entry);
            dirty.run();
            return true;
        }
        // Idempotent retry only when no newer claim with this ID is present.
        return !entryIds.contains(id) && journal.acknowledgedEntry(level, id, fingerprint);
    }

    void pruneAcknowledged(ServerLevel level, Runnable dirty) {
        TierSchematicJournal journal = TierSchematicJournal.get(level);
        // Quarantined records are inert. Reconcile on load, new conflict
        // or durable acknowledgement, not every tick of an unchanged queue.
        if (lastPruned == journal.acknowledgementCount()) return;
        lastPruned = journal.acknowledgementCount();
        boolean changed = conflicts.removeIf(entry -> {
            if (journal.hasEntryAcknowledgement(entryId(entry))) {
                if (!journal.acknowledgedEntry(level, entryId(entry), TierSchematicIdentity.fingerprint(entry)))
                    return false;
            } else if (!journal.isDiscarded(transaction(entry))) return false;
            journal.finishEscrow(transaction(entry), entryId(entry));
            release(entry);
            return true;
        });
        if (changed) dirty.run();
    }

    int conflictsAt(BlockPos pos) {
        int count = 0;
        for (CompoundTag entry : conflicts) if (entry.getLong("Origin") == pos.asLong()) count++;
        return count;
    }

    int pendingAt(BlockPos pos) {
        int count = active != null && active.getLong("Origin") == pos.asLong() ? 1 : 0;
        for (CompoundTag entry : entries) if (entry.getLong("Origin") == pos.asLong()) count++;
        return count;
    }
}
