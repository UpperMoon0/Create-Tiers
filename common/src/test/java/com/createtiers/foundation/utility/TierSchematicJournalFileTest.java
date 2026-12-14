package com.createtiers.foundation.utility;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
import static com.createtiers.foundation.utility.TierSchematicJournalFile.Kind.*;

final class TierSchematicJournalFileTest {
    @TempDir Path directory;
    private static final UUID SESSION = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID ID = UUID.fromString("20000000-0000-0000-0000-000000000002");

    private static TierSchematicJournalFile.Record record(TierSchematicJournalFile.Kind kind) {
        return new TierSchematicJournalFile.Record(kind, SESSION, ID, "minecraft:overworld", 17, 23,
                "test", "test receipts");
    }

    @Test void actualAbruptProcessExitRetainsDurablyAdmittedIntent() throws Exception {
        Path path = directory.resolve("crash.bin");
        String java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java").toString();
        // Gradle supplies the physical output directories: NeoForge's transformed
        // CodeSource can identify a union filesystem rather than a Java classpath.
        String classes = System.getProperty("createtiers.crashProbeClasspath");
        if (classes == null) {
            // Keep the isolated plain-JVM JUnit suite usable without Gradle.
            classes = Path.of(TierSchematicJournalFile.class.getProtectionDomain().getCodeSource()
                    .getLocation().toURI()) + System.getProperty("path.separator")
                    + Path.of(CrashProbe.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        }
        Process process = new ProcessBuilder(java, "-cp", classes, CrashProbe.class.getName(), path.toString())
                .redirectErrorStream(true).start();
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Crash subprocess timed out");
            assertEquals(17, process.exitValue(), new String(process.getInputStream().readAllBytes()));
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
        try (var journal = new TierSchematicJournalFile(path)) {
            assertEquals(record(INTENT), journal.recovery().ambiguous().get(ID));
        }
    }

    @Test void cleanCheckpointRetiresOnlyNonconflictedIntent() throws Exception {
        Path path = directory.resolve("clean.bin");
        UUID other = UUID.randomUUID();
        try (var journal = new TierSchematicJournalFile(path)) {
            journal.append(record(INTENT)).join();
            journal.append(new TierSchematicJournalFile.Record(INTENT, SESSION, other, "", 0, 0, "", "")).join();
            journal.append(record(CONFLICT)).join();
            journal.append(record(CLEAN)).join();
        }
        try (var journal = new TierSchematicJournalFile(path)) {
            assertTrue(journal.recovery().ambiguous().containsKey(ID));
            assertFalse(journal.recovery().ambiguous().containsKey(other));
            journal.append(record(ACK)).join();
        }
        try (var journal = new TierSchematicJournalFile(path)) {
            assertTrue(journal.recovery().ambiguous().isEmpty());
            assertTrue(journal.recovery().discarded().contains(ID));
        }
    }

    @Test void incompleteTrailingFrameCannotEraseEarlierAdmission() throws Exception {
        Path path = directory.resolve("torn.bin");
        try (var journal = new TierSchematicJournalFile(path)) { journal.append(record(INTENT)).join(); }
        long durableLength = Files.size(path);
        Files.write(path, new byte[]{0, 0, 0}, StandardOpenOption.APPEND);
        try (var journal = new TierSchematicJournalFile(path)) {
            assertEquals(durableLength, Files.size(path));
            assertTrue(journal.recovery().ambiguous().containsKey(ID));
        }
    }

    @Test void corruptedCompleteFrameFailsClosed() throws Exception {
        Path path = directory.resolve("corrupt.bin");
        try (var journal = new TierSchematicJournalFile(path)) { journal.append(record(INTENT)).join(); }
        byte[] bytes = Files.readAllBytes(path);
        bytes[bytes.length - 1] ^= 1;
        Files.write(path, bytes);
        assertThrows(java.io.IOException.class, () -> new TierSchematicJournalFile(path));
    }

    @Test void compactionRetainsConflictEvidenceAndAcknowledgementTombstones() throws Exception {
        Path path = directory.resolve("compact.bin");
        UUID cleaned = UUID.randomUUID(), acknowledged = UUID.randomUUID();
        try (var journal = new TierSchematicJournalFile(path)) {
            journal.append(record(INTENT)).join();
            journal.append(record(NOTE)).join();
            journal.append(record(CONFLICT)).join();
            journal.append(new TierSchematicJournalFile.Record(INTENT, SESSION, cleaned,
                    "minecraft:overworld", 17, 23, "test", "historical payment")).join();
            journal.append(new TierSchematicJournalFile.Record(INTENT, SESSION, acknowledged,
                    "minecraft:overworld", 17, 23, "test", "acknowledged payment")).join();
            journal.append(new TierSchematicJournalFile.Record(ACK, SESSION, acknowledged,
                    "minecraft:overworld", 17, 23, "operator-acknowledged", "operator and fingerprint")).join();
            journal.append(record(CLEAN)).join();
        }
        TierSchematicJournalFile.Recovery expected;
        try (var journal = new TierSchematicJournalFile(path)) {
            expected = journal.recovery();
        }
        long originalSize = Files.size(path);
        assertTrue(TierSchematicJournalFile.compact(path));
        assertTrue(Files.size(path) < originalSize);
        try (var journal = new TierSchematicJournalFile(path)) {
            assertEquals(expected, journal.recovery());
            assertTrue(journal.recovery().discarded().contains(acknowledged));
            assertFalse(journal.recovery().ambiguous().containsKey(cleaned));
        }
    }

    @Test void closingWriterDrainsEveryAcceptedRecord() throws Exception {
        Path path = directory.resolve("drain.bin");
        var journal = new TierSchematicJournalFile(path);
        var tickets = new java.util.ArrayList<java.util.concurrent.CompletableFuture<Void>>();
        for (int i = 0; i < 512; i++) {
            UUID id = new UUID(0, i + 1);
            tickets.add(journal.append(new TierSchematicJournalFile.Record(INTENT, SESSION, id,
                    "minecraft:overworld", 17, 23, "test", "receipt")));
        }
        journal.close();
        for (var ticket : tickets) {
            assertTrue(ticket.isDone(), "Accepted write was stranded by close");
            ticket.join();
        }
        try (var recovered = new TierSchematicJournalFile(path)) {
            assertEquals(512, recovered.recovery().ambiguous().size());
        }
    }

    public static final class CrashProbe {
        public static void main(String[] args) throws Exception {
            var journal = new TierSchematicJournalFile(Path.of(args[0]));
            journal.append(record(INTENT)).join();
            Runtime.getRuntime().halt(17);
        }
    }
}
