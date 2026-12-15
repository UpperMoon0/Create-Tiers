package com.createtiers.foundation.utility;

import com.createtiers.CreateTiers;
import com.createtiers.foundation.utility.TierSchematicJournalFile.Kind;
import com.createtiers.foundation.utility.TierSchematicJournalFile.EntryAck;
import com.createtiers.foundation.utility.TierSchematicJournalFile.Record;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * A durable intent precedes every paid shot and every recovery first resumed in
 * another server session. An unclean session is evidence of ambiguity, NOT
 * evidence that an extraction, placement, or refund definitely occurred.
 */
public final class TierSchematicJournal {
    private static final Map<MinecraftServer, TierSchematicJournal> WORLDS = new WeakHashMap<>();
    private static final UUID CONTROL = new UUID(0, 0);

    private record Origin(String dimension, long pos) {}

    public record Ticket(UUID id, CompletableFuture<Void> durable) {
        public boolean ready() { return durable.isDone() && !durable.isCompletedExceptionally(); }
        public boolean failed() { return durable.isCompletedExceptionally(); }
    }

    private final UUID session = UUID.randomUUID();
    private final TierSchematicJournalFile file;
    private final Map<UUID, Record> ambiguous = new LinkedHashMap<>();
    private final Map<Origin, Set<UUID>> blocked = new HashMap<>();
    private final Set<EntryAck> entryAcknowledgements = new HashSet<>();
    private final Set<UUID> acknowledgedIds = new HashSet<>();
    private final Set<UUID> discarded = new HashSet<>();
    private record Delivery(UUID parent, UUID entry, String fingerprint) {}
    private final Map<UUID, Delivery> deliveredReceipts = new HashMap<>();
    private final Set<UUID> completedFlights = new HashSet<>();
    // The durable journal still owns the original intent until a native
    // clean checkpoint. Only compact replay identities survive retirement
    // in memory; an escrow entry keeps its parent's live evidence until it
    // is delivered or explicitly reconciled.
    private final Set<UUID> retiredAdmissions = new HashSet<>();
    private final Set<UUID> completedEscrows = new HashSet<>();
    private final Map<UUID, Set<UUID>> escrowOwners = new HashMap<>();
    private volatile boolean recordFailure;
    private java.util.function.BiConsumer<String, UUID> boundaryObserver;

    void observeBoundaries(java.util.function.BiConsumer<String, UUID> observer) {
        boundaryObserver = observer;
    }

    void boundary(String stage, UUID id) {
        var observer = boundaryObserver;
        if (observer != null && id != null) observer.accept(stage, id);
    }

    private CompletableFuture<Void> record(Record record) {
        return file.append(record).whenComplete((result, error) -> {
            if (error != null) recordFailure = true;
        });
    }

    public boolean flightCompleted(UUID id) { return completedFlights.contains(id); }
    public void completeFlight(UUID id) {
        finishPayment(id, "flight-finished", "Native flight retired");
    }

    public void abandonPayment(UUID id) {
        finishPayment(id, "abandoned-before-extraction", "Plan changed without mutation");
    }

    public void compensatedPayment(UUID id) {
        finishPayment(id, "payment-compensated", "Extraction failed; retained remainders belong to escrow");
    }

    private void finishPayment(UUID id, String operation, String detail) {
        if (id == null || !completedFlights.add(id)) return;
        note(id, operation, detail);
        retireIfUnused(id);
    }

    // Keep only recent proof in this server session. The existing UUID
    // tombstones still prevent payout if the proof has aged out.
    private record Completion(String dimension, UUID parent, String fingerprint) {}
    private final java.util.LinkedHashMap<UUID, Completion> proofs = new java.util.LinkedHashMap<>();
    private static final int MAX_COMPLETION_PROOFS = 4096;

    void recordCompletion(String dimension, UUID parent, UUID entry, String fingerprint) {
        proofs.putIfAbsent(entry, new Completion(dimension, parent, fingerprint));
        if (proofs.size() > MAX_COMPLETION_PROOFS) proofs.remove(proofs.keySet().iterator().next());
    }

    boolean matchesCompletion(String dimension, UUID parent, UUID entry, String fingerprint) {
        return new Completion(dimension, parent, fingerprint).equals(proofs.get(entry));
    }

    long acknowledgementCount() { return (long) discarded.size() + entryAcknowledgements.size(); }

    boolean escrowCompleted(UUID entry) { return completedEscrows.contains(entry); }

    void retainEscrow(UUID parent, UUID entry) {
        if (isDiscarded(parent) || escrowCompleted(entry)) return;
        escrowOwners.computeIfAbsent(parent, ignored -> new HashSet<>()).add(entry);
    }

    void finishEscrow(UUID parent, UUID entry) {
        completedEscrows.add(entry);
        Set<UUID> entries = escrowOwners.get(parent);
        if (entries != null && entries.remove(entry) && entries.isEmpty()) escrowOwners.remove(parent);
        retireIfUnused(parent);
    }

    private void retireIfUnused(UUID id) {
        if (escrowOwners.containsKey(id)) return;
        Record intent = currentEvidence.get(id);
        boolean escrowOnly = intent != null && ("resume-escrow".equals(intent.operation())
                || "refund".equals(intent.operation()));
        if (!completedFlights.contains(id) && !escrowOnly && !isDiscarded(id) && !isAmbiguous(id)) return;
        Ticket ticket = admitted.remove(id);
        if (ticket != null && ticket.ready() && !isDiscarded(id) && !isAmbiguous(id))
            retiredAdmissions.add(id);
        currentEvidence.remove(id);
    }

    // Keep the measured state directly testable without inspecting private
    // maps or counting the journal writer's independent pending queue.
    int liveTickets() { return admitted.size(); }
    int liveEvidence() { return currentEvidence.size(); }
    private final Map<UUID, Ticket> admitted = new HashMap<>();
    private final Map<UUID, Record> currentEvidence = new HashMap<>();

    TierSchematicJournal(Path path) throws IOException {
        file = new TierSchematicJournalFile(path);
        discarded.addAll(file.recovery().discarded());
        entryAcknowledgements.addAll(file.recovery().discardedEntries());
        for (EntryAck ack : entryAcknowledgements) acknowledgedIds.add(ack.entry());
        for (Record record : file.recovery().ambiguous().values()) addConflict(record);
        if (!ambiguous.isEmpty())
            CreateTiers.LOGGER.warn("Retained {} ambiguous schematic transactions after an unclean server session. "
                    + "Inspect with /createtiers recovery list; no automatic replay.", ambiguous.size());
    }

    public static synchronized void open(MinecraftServer server) {
        if (WORLDS.containsKey(server)) return;
        try {
            Path path = server.getWorldPath(LevelResource.ROOT).resolve("createtiers-schematic-journal.bin");
            WORLDS.put(server, new TierSchematicJournal(path));
        } catch (IOException e) {
            throw new IllegalStateException("Could not read durable Create Tiers schematic journal", e);
        }
    }

    public static synchronized TierSchematicJournal get(ServerLevel level) {
        MinecraftServer server = level.getServer();
        open(server);
        return WORLDS.get(server);
    }

    /** Only call after native saveAllChunks has returned with flush=true. */
    public static synchronized void checkpointAndClose(MinecraftServer server) {
        TierSchematicJournal journal = WORLDS.remove(server);
        if (journal == null) return;
        try {
            journal.closeAfterCheckpoint();
        } catch (Exception ex) {
            CreateTiers.LOGGER.error("Could not checkpoint schematic journal; next startup must quarantine it", ex);
            try { journal.file.close(); } catch (IOException ignored) {}
        }
    }

    void closeAfterCheckpoint() throws IOException {
        // An explicit conflict is retained across this checkpoint.
        if (!recordFailure && file.healthy())
            record(new Record(Kind.CLEAN, session, CONTROL, "", 0, 0, "native-final-flush", "")).join();
        file.close();
    }

    void closeUnclean() throws IOException { file.close(); }

    private static String dimension(ServerLevel level) { return level.dimension().location().toString(); }

    public boolean isAdmitted(UUID id) {
        Ticket ticket = admitted.get(id);
        return retiredAdmissions.contains(id) || ticket != null && ticket.ready();
    }

    public boolean isAmbiguous(UUID id) { return id != null && ambiguous.containsKey(id); }

    boolean hasEntryAcknowledgement(UUID entry) { return acknowledgedIds.contains(entry); }

    public boolean acknowledgedEntry(ServerLevel level, UUID entry, String fingerprint) {
        return fingerprint != null && !fingerprint.isEmpty()
                && entryAcknowledgements.contains(new EntryAck(entry, dimension(level), fingerprint));
    }

    public boolean isDiscarded(UUID id) { return id != null && discarded.contains(id); }

    public boolean blockedAt(ServerLevel level, BlockPos origin) {
        return recordFailure || !file.healthy() || blocked.containsKey(new Origin(dimension(level), origin.asLong()));
    }

    public Ticket admit(ServerLevel level, UUID id, BlockPos origin, BlockPos target,
            String operation, String evidence) {
        return admit(dimension(level), id, origin.asLong(), target.asLong(), operation, evidence);
    }

    Ticket admit(String dimension, UUID id, long origin, long target, String operation, String evidence) {
        if (isAmbiguous(id) || isDiscarded(id) || recordFailure || !file.healthy()
                || blocked.containsKey(new Origin(dimension, origin)))
            return new Ticket(id, CompletableFuture.failedFuture(new IllegalStateException("Unresolved schematic transaction")));
        Ticket existing = admitted.get(id);
        if (existing != null) return existing;
        if (retiredAdmissions.contains(id))
            return new Ticket(id, CompletableFuture.completedFuture(null));
        if (completedFlights.contains(id))
            return new Ticket(id, CompletableFuture.failedFuture(new IllegalStateException("Retired schematic transaction")));
        Record record = new Record(Kind.INTENT, session, id, dimension, origin, target, operation, evidence);
        currentEvidence.put(id, record);
        Ticket ticket = new Ticket(id, record(record));
        admitted.put(id, ticket);
        return ticket;
    }

    public void note(UUID id, String operation, String evidence) {
        Record intent = currentEvidence.get(id);
        if (intent == null) return;
        record(new Record(Kind.NOTE, session, id, intent.dimension(), intent.origin(), intent.target(),
                operation, evidence));
    }

    private void addConflict(Record record) {
        ambiguous.put(record.id(), record);
        blocked.computeIfAbsent(new Origin(record.dimension(), record.origin()), ignored -> new HashSet<>())
                .add(record.id());
    }

    public void conflict(ServerLevel level, UUID id, BlockPos origin, BlockPos target, String reason) {
        if (isDiscarded(id) || isAmbiguous(id)) return;
        Record intent = currentEvidence.get(id);
        if (intent == null) {
            // A previously retired admission still has its original durable
            // INTENT. Never replace that evidence with a new synthetic intent.
            boolean previouslyAdmitted = retiredAdmissions.remove(id);
            intent = new Record(Kind.INTENT, session, id, dimension(level), origin.asLong(), target.asLong(),
                    "ambiguous", previouslyAdmitted ? "Original payment evidence retained in world journal" : reason);
            if (!previouslyAdmitted) record(intent);
        }
        Record conflict = new Record(Kind.INTENT, intent.session(), id, intent.dimension(),
                intent.origin(), intent.target(), "conflict", intent.evidence() + "\nConflict: " + reason);
        addConflict(conflict);
        record(new Record(Kind.NOTE, session, id, intent.dimension(), intent.origin(), intent.target(),
                "conflict", reason));
        record(new Record(Kind.CONFLICT, session, id, intent.dimension(), intent.origin(), intent.target(),
                "conflict", reason));
        retireIfUnused(id);
    }

    public boolean delivered(UUID receipt) { return deliveredReceipts.containsKey(receipt); }

    boolean matchesDelivery(UUID parent, UUID entry, UUID receipt, net.minecraft.nbt.CompoundTag stack) {
        return new Delivery(parent, entry, TierSchematicIdentity.fingerprint(stack)).equals(deliveredReceipts.get(receipt));
    }

    public void delivered(UUID parent, UUID receipt, String evidence) {
        delivered(parent, parent, receipt, evidence);
    }

    void delivered(UUID parent, UUID entry, UUID receipt, String evidence) {
        if (deliveredReceipts.putIfAbsent(receipt, new Delivery(parent, entry, evidence)) != null) return;
        Record intent = currentEvidence.get(parent);
        if (intent != null)
            record(new Record(Kind.DELIVERED, session, parent, intent.dimension(), intent.origin(),
                    intent.target(), receipt.toString(), evidence));
    }

    public List<Record> list(int page, int pageSize) {
        if (page < 0 || pageSize <= 0) return List.of();
        long skip = (long) page * pageSize;
        if (skip >= ambiguous.size()) return List.of();
        return ambiguous.values().stream().skip(skip).limit(pageSize).toList();
    }

    public Record inspect(UUID id) { return ambiguous.get(id); }

    public static String confirmation(Record record) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(record.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * An operator explicitly confirms external reconciliation. No item is
     * spawned, extracted, or restored by this operation, including retries.
     */
    public boolean acknowledge(UUID id, String confirmation, String operator) {
        if (discarded.contains(id)) return true;
        Record record = ambiguous.get(id);
        if (record == null || !confirmation(record).equals(confirmation)) return false;
        record(new Record(Kind.ACK, session, id, record.dimension(), record.origin(),
                record.target(), "operator-acknowledged", operator + "\nFingerprint: " + confirmation)).join();
        discarded.add(id);
        ambiguous.remove(id);
        retireIfUnused(id);
        retiredAdmissions.remove(id);
        Origin origin = new Origin(record.dimension(), record.origin());
        Set<UUID> ids = blocked.get(origin);
        if (ids != null && ids.remove(id) && ids.isEmpty()) blocked.remove(origin);
        return true;
    }

    boolean acknowledgeEscrow(ServerLevel level, UUID id, BlockPos origin, String fingerprint, String operator) {
        if (acknowledgedEntry(level, id, fingerprint)) return true;
        if (!fingerprint.matches("[0-9a-f]{64}")) return false;
        // Caller has compared the complete current quarantined record against
        // the supplied dry-run fingerprint. A pending active receipt is never
        // eligible for this operation.
        record(new Record(Kind.ACK, session, id, dimension(level), origin.asLong(), origin.asLong(),
                "operator-acknowledged-escrow", operator + "\nFingerprint: " + fingerprint)).join();
        entryAcknowledgements.add(new EntryAck(id, dimension(level), fingerprint));
        acknowledgedIds.add(id);
        return true;
    }
}
