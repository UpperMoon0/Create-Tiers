package com.createtiers.foundation.utility;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

final class TierSchematicJournalLifecycleTest {
    @TempDir Path directory;

    private static TierSchematicJournal.Ticket admit(TierSchematicJournal journal, UUID id, String operation) {
        return journal.admit("minecraft:overworld", id, 17, 23, operation, "inventory=".repeat(256));
    }

    @Test void completionProofIsScopedAndEvictionCannotPermitPayout() throws Exception {
        var journal = new TierSchematicJournal(directory.resolve("proofs.bin"));
        try {
            UUID parent = UUID.randomUUID(), entry = UUID.randomUUID();
            journal.recordCompletion("overworld", parent, entry, "original");
            journal.finishEscrow(parent, entry);
            assertTrue(journal.matchesCompletion("overworld", parent, entry, "original"));
            assertFalse(journal.matchesCompletion("nether", parent, entry, "original"));
            assertFalse(journal.matchesCompletion("overworld", UUID.randomUUID(), entry, "original"));
            assertFalse(journal.matchesCompletion("overworld", parent, entry, "partial"));
            for (int i = 0; i < 4096; i++)
                journal.recordCompletion("overworld", parent, UUID.randomUUID(), "other");
            assertTrue(journal.escrowCompleted(entry));
            assertFalse(journal.matchesCompletion("overworld", parent, entry, "original"));
        } finally {
            journal.closeUnclean();
        }
    }

    @Test void sustainedPrintingReleasesEvidenceAndTicketsButRetainsReplayProtection() throws Exception {
        Path path = directory.resolve("sustained.bin");
        UUID first = null;
        var journal = new TierSchematicJournal(path);
        try {
            // Batch admissions just as independent cannons do. Do not allow
            // test-induced writer saturation to stand in for production work.
            for (int batch = 0; batch < 100; batch++) {
                List<TierSchematicJournal.Ticket> tickets = new ArrayList<>();
                for (int shot = 0; shot < 100; shot++) {
                    UUID id = UUID.randomUUID();
                    if (first == null) first = id;
                    tickets.add(admit(journal, id, "extract"));
                }
                for (var ticket : tickets) ticket.durable().join();
                for (var ticket : tickets) {
                    journal.completeFlight(ticket.id());
                    journal.completeFlight(ticket.id());
                    assertTrue(journal.flightCompleted(ticket.id()));
                    assertTrue(journal.isAdmitted(ticket.id()));
                }
                assertEquals(0, journal.liveTickets());
                assertEquals(0, journal.liveEvidence());
            }
            assertTrue(journal.flightCompleted(first));
            assertTrue(journal.isAdmitted(first));
        } finally {
            journal.closeAfterCheckpoint();
        }
        var reopened = new TierSchematicJournal(path);
        try {
            assertFalse(reopened.flightCompleted(first));
            assertFalse(reopened.isAmbiguous(first));
            assertEquals(0, reopened.liveTickets());
            assertEquals(0, reopened.liveEvidence());
        } finally {
            reopened.closeUnclean();
        }
    }

    @Test void flightRetirementDoesNotReleaseEvidenceWhileEitherRefundIsPending() throws Exception {
        var journal = new TierSchematicJournal(directory.resolve("pending.bin"));
        try {
            UUID parent = UUID.randomUUID(), one = UUID.randomUUID(), two = UUID.randomUUID();
            UUID receipt = UUID.randomUUID();
            admit(journal, parent, "extract").durable().join();
            journal.retainEscrow(parent, one);
            journal.retainEscrow(parent, two);
            journal.retainEscrow(parent, two); // SavedData reload is idempotent
            journal.completeFlight(parent);
            assertTrue(journal.flightCompleted(parent));
            assertEquals(1, journal.liveEvidence());
            assertEquals(1, journal.liveTickets());
            journal.delivered(parent, receipt, "refund item");
            journal.finishEscrow(parent, one);
            assertTrue(journal.delivered(receipt));
            assertTrue(journal.escrowCompleted(one));
            assertFalse(journal.escrowCompleted(two));
            assertEquals(1, journal.liveEvidence());
            journal.retainEscrow(parent, one); // stale completed entry cannot reacquire ownership
            journal.finishEscrow(parent, two);
            assertEquals(0, journal.liveEvidence());
            assertEquals(0, journal.liveTickets());
            assertTrue(journal.delivered(receipt));
            assertTrue(journal.isAdmitted(parent));
        } finally {
            journal.closeUnclean();
        }
        var reopened = new TierSchematicJournal(directory.resolve("pending.bin"));
        try {
            assertEquals(1, reopened.list(0, 20).size());
            assertTrue(reopened.list(0, 20).get(0).evidence().contains("inventory="));
        } finally {
            reopened.closeUnclean();
        }
    }

    @Test void escrowCompletingBeforeFlightAndStandaloneRefundsRetireAtCorrectBoundary() throws Exception {
        var journal = new TierSchematicJournal(directory.resolve("ownership.bin"));
        try {
            UUID parent = UUID.randomUUID(), entry = UUID.randomUUID();
            admit(journal, parent, "extract").durable().join();
            journal.retainEscrow(parent, entry);
            journal.finishEscrow(parent, entry);
            assertEquals(1, journal.liveEvidence());
            journal.completeFlight(parent);
            assertEquals(0, journal.liveEvidence());
            UUID refund = UUID.randomUUID();
            journal.retainEscrow(refund, refund);
            admit(journal, refund, "resume-escrow").durable().join();
            journal.finishEscrow(refund, refund);
            assertEquals(0, journal.liveEvidence());
            assertEquals(0, journal.liveTickets());
            assertTrue(journal.escrowCompleted(refund));
            assertTrue(journal.isAdmitted(refund));
            UUID abandoned = UUID.randomUUID();
            admit(journal, abandoned, "extract").durable().join();
            journal.abandonPayment(abandoned);
            assertEquals(0, journal.liveEvidence());
            assertEquals(0, journal.liveTickets());
            assertTrue(journal.flightCompleted(abandoned));
        } finally {
            journal.closeUnclean();
        }
    }
}
