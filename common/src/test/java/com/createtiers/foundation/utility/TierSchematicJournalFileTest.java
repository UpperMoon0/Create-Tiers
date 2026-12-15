package com.createtiers.foundation.utility;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.ByteBuffer;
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

    @Test void flightEntryAcknowledgementPreservesParentThroughReplayAndCompaction() throws Exception {
        Path path = directory.resolve("flight-ack.bin");
        try (var journal = new TierSchematicJournalFile(path)) {
            journal.append(record(INTENT)).join();
            journal.append(record(CONFLICT)).join();
            journal.append(new TierSchematicJournalFile.Record(NOTE, SESSION, UUID.randomUUID(),
                    "minecraft:overworld", 1, 1, "obsolete", "reclaim this frame")).join();
            journal.append(new TierSchematicJournalFile.Record(ACK, SESSION, ID, "minecraft:overworld",
                    17, 17, "operator-acknowledged-escrow", "operator\nFingerprint: " + "a".repeat(64))).join();
            journal.append(new TierSchematicJournalFile.Record(ACK, SESSION, ID, "minecraft:the_nether",
                    17, 17, "operator-acknowledged-escrow", "legacy without fingerprint")).join();
        }
        for (int boot = 0; boot < 2; boot++) {
            if (boot == 1) assertTrue(TierSchematicJournalFile.compact(path));
            try (var journal = new TierSchematicJournalFile(path)) {
                var acks = journal.recovery().discardedEntries();
                assertEquals(2, acks.size());
                assertTrue(acks.contains(new TierSchematicJournalFile.EntryAck(ID, "minecraft:overworld", "a".repeat(64))));
                assertTrue(acks.contains(new TierSchematicJournalFile.EntryAck(ID, "minecraft:the_nether", "")));
                assertFalse(acks.contains(new TierSchematicJournalFile.EntryAck(ID, "minecraft:the_nether", "a".repeat(64))));
                assertFalse(acks.contains(new TierSchematicJournalFile.EntryAck(ID, "minecraft:overworld", "b".repeat(64))));
                assertFalse(journal.recovery().discarded().contains(ID));
                assertTrue(journal.recovery().ambiguous().containsKey(ID));
            }
        }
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
        Files.write(path, new byte[]{0x43, 0x54, 0x4a}, StandardOpenOption.APPEND); // partial CTJ2 header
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
        assertArrayEquals(bytes, Files.readAllBytes(path));
        assertThrows(java.io.IOException.class, () -> TierSchematicJournalFile.compact(path));
        assertArrayEquals(bytes, Files.readAllBytes(path));
    }

    @Test void corruptedLengthCannotEraseTwoDurableIntentsDuringRecoveryOrCompaction() throws Exception {
        Path path = directory.resolve("length.bin");
        UUID second = UUID.randomUUID();
        try (var journal = new TierSchematicJournalFile(path)) {
            journal.append(record(INTENT)).join();
            journal.append(new TierSchematicJournalFile.Record(INTENT, SESSION, second,
                    "minecraft:overworld", 31, 47, "second", "distinct payment")).join();
        }
        try (var journal = new TierSchematicJournalFile(path)) {
            assertEquals(2, journal.recovery().ambiguous().size());
        }
        byte[] original = Files.readAllBytes(path);
        assertEquals(0x43544a32, ByteBuffer.wrap(original).getInt());
        // Increase the first frame length beyond EOF, but below MAX_FRAME.
        byte[] corrupt = original.clone();
        corrupt[6] ^= 2;
        assertTrue(ByteBuffer.wrap(corrupt).getInt(4) > original.length - 16);
        Files.write(path, corrupt);
        assertThrows(java.io.IOException.class, () -> new TierSchematicJournalFile(path));
        assertArrayEquals(corrupt, Files.readAllBytes(path));
        assertThrows(java.io.IOException.class, () -> TierSchematicJournalFile.compact(path));
        assertArrayEquals(corrupt, Files.readAllBytes(path));
        Files.write(path, original);
        try (var journal = new TierSchematicJournalFile(path)) {
            assertTrue(journal.recovery().ambiguous().containsKey(second));
            assertTrue(journal.recovery().ambiguous().containsKey(ID));
        }
    }

    @Test void protectedHeaderAllowsGenuinelyTornPayloadAndCompaction() throws Exception {
        Path path = directory.resolve("payload-tail.bin");
        long firstEnd;
        try (var journal = new TierSchematicJournalFile(path)) {
            journal.append(record(INTENT)).join();
            firstEnd = Files.size(path);
            journal.append(new TierSchematicJournalFile.Record(INTENT, SESSION, UUID.randomUUID(),
                    "minecraft:overworld", 99, 100, "torn", "incomplete payload")).join();
        }
        byte[] original = Files.readAllBytes(path);
        byte[] torn = java.util.Arrays.copyOf(original, (int) firstEnd + 16 + 3);
        Files.write(path, torn);
        assertTrue(TierSchematicJournalFile.compact(path));
        assertEquals(firstEnd, Files.size(path));
        assertArrayEquals(java.util.Arrays.copyOf(original, (int) firstEnd), Files.readAllBytes(path));
        Files.write(path, torn);
        try (var journal = new TierSchematicJournalFile(path)) {
            assertEquals(firstEnd, Files.size(path));
            assertEquals(1, journal.recovery().ambiguous().size());
            assertEquals(record(INTENT), journal.recovery().ambiguous().get(ID));
        }
    }

    @Test void legacyCompleteFramesReadButUntrustedLegacyTailNeverTruncates() throws Exception {
        Path modern = directory.resolve("modern.bin"), legacy = directory.resolve("legacy.bin");
        try (var journal = new TierSchematicJournalFile(modern)) {
            journal.append(record(INTENT)).join();
            journal.append(new TierSchematicJournalFile.Record(INTENT, SESSION, UUID.randomUUID(),
                    "minecraft:overworld", 8, 9, "second", "payment")).join();
        }
        ByteBuffer source = ByteBuffer.wrap(Files.readAllBytes(modern));
        var bytes = new java.io.ByteArrayOutputStream();
        while (source.hasRemaining()) {
            assertEquals(0x43544a32, source.getInt());
            int length = source.getInt(), checksum = source.getInt();
            source.getInt();
            byte[] payload = new byte[length];
            source.get(payload);
            bytes.write(ByteBuffer.allocate(8).putInt(length).putInt(checksum).array());
            bytes.write(payload);
        }
        byte[] original = bytes.toByteArray();
        Files.write(legacy, original);
        try (var journal = new TierSchematicJournalFile(legacy)) {
            assertEquals(2, journal.recovery().ambiguous().size());
            journal.append(record(NOTE)).join(); // mixed legacy and protected v2
        }
        try (var journal = new TierSchematicJournalFile(legacy)) {
            assertEquals(2, journal.recovery().ambiguous().size());
        }
        byte[] corrupt = original.clone();
        corrupt[2] ^= 2; // exact original review reproduction
        Files.write(legacy, corrupt);
        assertThrows(java.io.IOException.class, () -> new TierSchematicJournalFile(legacy));
        assertArrayEquals(corrupt, Files.readAllBytes(legacy));
        assertThrows(java.io.IOException.class, () -> TierSchematicJournalFile.compact(legacy));
        assertArrayEquals(corrupt, Files.readAllBytes(legacy));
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
