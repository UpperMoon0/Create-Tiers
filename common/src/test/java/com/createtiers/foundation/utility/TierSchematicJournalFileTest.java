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
        // Use exact class locations, not Gradle's worker bootstrap classpath.
        String classes = Path.of(TierSchematicJournalFile.class.getProtectionDomain().getCodeSource()
                .getLocation().toURI()) + System.getProperty("path.separator")
                + Path.of(CrashProbe.class.getProtectionDomain().getCodeSource().getLocation().toURI());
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

    public static final class CrashProbe {
        public static void main(String[] args) throws Exception {
            var journal = new TierSchematicJournalFile(Path.of(args[0]));
            journal.append(record(INTENT)).join();
            Runtime.getRuntime().halt(17);
        }
    }
}
