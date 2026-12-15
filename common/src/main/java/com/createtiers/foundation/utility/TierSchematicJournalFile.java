package com.createtiers.foundation.utility;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.CRC32;

/**
 * Framed, checksummed write-ahead journal. One writer batches independent
 * admissions and forces their bytes before completing their futures.
 * No Minecraft objects or capability callbacks are accessed on that thread.
 */
public final class TierSchematicJournalFile implements AutoCloseable {
    // Compaction is opportunistic and never drops unresolved evidence or
    // acknowledgement tombstones. It runs before any writer is opened.
    private static final long COMPACT_THRESHOLD = 4L * 1024 * 1024;
    private static final int MAX_FRAME = 16 * 1024 * 1024;
    private static final int BATCH_BYTES = 32 * 1024 * 1024;
    private static final int MAX_PENDING = 4096;
    private static final long MAX_QUEUED_BYTES = 64L * 1024 * 1024;
    private static final String VERSION = "CTJ1"; // payload schema
    private static final int FRAME_V2 = 0x43544a32; // CTJ2; not a valid legacy length
    private static final int HEADER_BYTES = 16;
    private static final int LEGACY_HEADER_BYTES = 8;

    public enum Kind { INTENT, NOTE, DELIVERED, CONFLICT, ACK, CLEAN }

    public record Record(Kind kind, UUID session, UUID id, String dimension,
                         long origin, long target, String operation, String evidence) {
        public Record {
            java.util.Objects.requireNonNull(kind);
            java.util.Objects.requireNonNull(session);
            java.util.Objects.requireNonNull(id);
            java.util.Objects.requireNonNull(dimension);
            java.util.Objects.requireNonNull(operation);
            java.util.Objects.requireNonNull(evidence);
        }
    }

    /** CTJ2 stores the entry fingerprint on the final line of the audit text.
     * A legacy/malformed entry ACK is a warning, never permission to prune. */
    public record EntryAck(UUID entry, String dimension, String fingerprint) {
        static EntryAck from(Record record) {
            String marker = "\nFingerprint: ";
            int start = record.evidence().lastIndexOf(marker);
            String value = start < 0 ? "" : record.evidence().substring(start + marker.length());
            return new EntryAck(record.id(), record.dimension(), value.matches("[0-9a-f]{64}") ? value : "");
        }
    }

    public record Recovery(Map<UUID, Record> ambiguous, Set<UUID> discarded, Set<EntryAck> discardedEntries) {
        public Recovery {
            ambiguous = Map.copyOf(ambiguous);
            discarded = Set.copyOf(discarded);
            discardedEntries = Set.copyOf(discardedEntries);
        }
    }

    private record Write(byte[] bytes, CompletableFuture<Void> result) {}
    private record Scan(Recovery recovery, long validEnd) {}
    private record Frame(byte[] payload, Record record) {}

    private final FileChannel channel;
    private final Recovery recovery;
    private final ExecutorService writer;
    private final ConcurrentLinkedQueue<Write> queue = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean scheduled = new AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicLong queuedBytes = new java.util.concurrent.atomic.AtomicLong();
    private volatile IOException failure;
    private volatile boolean closed;

    public TierSchematicJournalFile(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        if (Files.exists(path) && Files.size(path) >= COMPACT_THRESHOLD) compact(path);
        channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        try {
            Scan scan = readRecovery(channel);
            recovery = scan.recovery();
            // Only a successful full scan can repair a provably incomplete
            // v2 append. A corrupt or uncertain legacy frame is never truncated.
            if (channel.size() != scan.validEnd()) {
                channel.truncate(scan.validEnd());
                channel.force(true);
            }
            channel.position(scan.validEnd());
            // Establish the file before allowing durable admission.
            channel.force(true);
            // Persist the directory entry on filesystems supporting directory fsync.
            syncDirectory(path.getParent());
        } catch (IOException | RuntimeException ex) {
            channel.close();
            throw ex;
        }
        writer = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "CreateTiers-schematic-journal");
            thread.setDaemon(true);
            return thread;
        });
    }

    private static void syncDirectory(Path path) throws IOException {
        if (!System.getProperty("os.name", "").startsWith("Windows")) {
            try (FileChannel directory = FileChannel.open(path, StandardOpenOption.READ)) {
                directory.force(true);
            }
        }
    }

    /**
     * Copy exact retained frames into a replacement journal and force it before
     * a same-directory atomic rename. Never rewrite an in-use journal; callers
     * invoke this only before constructing its writer. If atomic replacement
     * is not available, leave the original intact.
     */
    static boolean compact(Path path) throws IOException {
        Path replacement = Files.createTempFile(path.getParent(), ".createtiers-journal-", ".tmp");
        try {
            boolean reclaim;
            try (FileChannel input = FileChannel.open(path, StandardOpenOption.READ);
                 FileChannel output = FileChannel.open(replacement, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                Scan scan = readRecovery(input); // never edits the original
                Recovery retained = scan.recovery();
                input.position(0);
                while (input.position() < scan.validEnd()) {
                    Frame frame = readFrame(input);
                    if (frame == null || input.position() > scan.validEnd())
                        throw new IOException("Journal changed during compaction");
                    Record record = frame.record();
                    if (record.kind() != Kind.ACK && !retained.ambiguous().containsKey(record.id())) continue;
                    writeFrame(output, frame.payload());
                }
                reclaim = output.size() < input.size();
                if (reclaim) output.force(true);
            }
            if (!reclaim) return false;
            try {
                Files.move(replacement, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                return false;
            }
            syncDirectory(path.getParent());
            return true;
        } finally {
            Files.deleteIfExists(replacement);
        }
    }

    public Recovery recovery() { return recovery; }

    public boolean healthy() { return failure == null && !closed; }

    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }

    private static byte[] serialize(Record record) {
        return String.join("\t", VERSION, record.kind().name(), record.session().toString(), record.id().toString(),
                encode(record.dimension()), Long.toString(record.origin()), Long.toString(record.target()),
                encode(record.operation()), encode(record.evidence())).getBytes(StandardCharsets.UTF_8);
    }

    private static Record deserialize(byte[] payload) throws IOException {
        try {
            String[] fields = new String(payload, StandardCharsets.UTF_8).split("\t", -1);
            if (fields.length != 9 || !VERSION.equals(fields[0])) throw new IllegalArgumentException("Unknown journal format");
            return new Record(Kind.valueOf(fields[1]), UUID.fromString(fields[2]), UUID.fromString(fields[3]),
                    decode(fields[4]), Long.parseLong(fields[5]), Long.parseLong(fields[6]),
                    decode(fields[7]), decode(fields[8]));
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid schematic journal record", ex);
        }
    }

    private static int crc(byte[] payload) {
        return crc(payload, payload.length);
    }

    private static int crc(byte[] bytes, int length) {
        CRC32 crc = new CRC32();
        crc.update(bytes, 0, length);
        return (int) crc.getValue();
    }

    private static void writeFrame(FileChannel channel, byte[] payload) throws IOException {
        ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES);
        header.putInt(FRAME_V2).putInt(payload.length).putInt(crc(payload));
        header.putInt(crc(header.array(), HEADER_BYTES - Integer.BYTES)).flip();
        while (header.hasRemaining()) channel.write(header);
        ByteBuffer data = ByteBuffer.wrap(payload);
        while (data.hasRemaining()) channel.write(data);
    }

    /**
     * A complete v2 header must validate before its length can be trusted.
     * Complete v1 records remain readable, but an incomplete legacy record
     * cannot prove that its unprotected length is not corrupt: fail closed.
     */
    private static Frame readFrame(FileChannel channel) throws IOException {
        ByteBuffer prefix = ByteBuffer.allocate(Integer.BYTES);
        if (!readFully(channel, prefix)) {
            byte[] magic = ByteBuffer.allocate(Integer.BYTES).putInt(FRAME_V2).array();
            for (int i = 0; i < prefix.position(); i++)
                if (prefix.array()[i] != magic[i])
                    throw new IOException("Untrusted incomplete schematic journal header");
            return null;
        }
        int first = prefix.getInt();
        boolean protectedHeader = first == FRAME_V2;
        int size, expectedCrc;
        if (protectedHeader) {
            ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES);
            header.putInt(first);
            if (!readFully(channel, header)) return null;
            header.getInt(); // magic
            size = header.getInt();
            expectedCrc = header.getInt();
            if (header.getInt() != crc(header.array(), HEADER_BYTES - Integer.BYTES))
                throw new IOException("Schematic journal header checksum mismatch");
        } else {
            size = first;
            ByteBuffer checksum = ByteBuffer.allocate(LEGACY_HEADER_BYTES - Integer.BYTES);
            if (!readFully(channel, checksum))
                throw new IOException("Untrusted incomplete legacy schematic journal header");
            expectedCrc = checksum.getInt();
        }
        if (size <= 0 || size > MAX_FRAME)
            throw new IOException("Invalid schematic journal frame size");
        if (size > channel.size() - channel.position()) {
            if (protectedHeader) return null;
            throw new IOException("Untrusted incomplete legacy schematic journal frame");
        }
        ByteBuffer payload = ByteBuffer.allocate(size);
        if (!readFully(channel, payload))
            throw new IOException("Journal changed while reading a complete frame");
        if (crc(payload.array()) != expectedCrc)
            throw new IOException("Schematic journal checksum mismatch");
        return new Frame(payload.array(), deserialize(payload.array()));
    }

    private static boolean readFully(FileChannel channel, ByteBuffer target) throws IOException {
        while (target.hasRemaining()) {
            if (channel.read(target) < 0) return false;
        }
        target.flip();
        return true;
    }

    private static Scan readRecovery(FileChannel channel) throws IOException {
        Map<UUID, Record> intents = new LinkedHashMap<>();
        Set<UUID> clean = new HashSet<>();
        Set<UUID> discarded = new HashSet<>();
        Set<EntryAck> discardedEntries = new HashSet<>();
        Set<UUID> conflicts = new HashSet<>();
        channel.position(0);
        long validEnd = 0;
        while (channel.position() < channel.size()) {
            Frame frame = readFrame(channel);
            if (frame == null) break;
            Record record = frame.record();
            switch (record.kind()) {
                case INTENT -> intents.put(record.id(), record);
                case NOTE -> {
                    Record intent = intents.get(record.id());
                    if (intent != null && intent.session().equals(record.session()))
                        intents.put(record.id(), new Record(Kind.INTENT, intent.session(), intent.id(),
                                intent.dimension(), intent.origin(), intent.target(), record.operation(),
                                intent.evidence() + "\nLast observation: " + record.evidence()));
                }
                case CONFLICT -> conflicts.add(record.id());
                case CLEAN -> {
                    clean.add(record.session());
                    intents.values().removeIf(intent -> record.session().equals(intent.session())
                            && !conflicts.contains(intent.id()));
                }
                case ACK -> {
                    // CTJ2 already recorded the scope in the operation, even when
                    // the entry ID and its parent transaction were identical.
                    if ("operator-acknowledged-escrow".equals(record.operation())) discardedEntries.add(EntryAck.from(record));
                    else discarded.add(record.id());
                }
                case DELIVERED -> { /* Its parent intent determines crash ambiguity. */ }
            }
            validEnd = channel.position();
        }
        intents.values().removeIf(record -> (clean.contains(record.session()) && !conflicts.contains(record.id())) || discarded.contains(record.id()));
        return new Scan(new Recovery(intents, discarded, discardedEntries), validEnd);
    }

    public synchronized CompletableFuture<Void> append(Record record) {
        if (!healthy()) return CompletableFuture.failedFuture(
                failure != null ? failure : new IOException("Schematic journal closed"));
        byte[] payload = serialize(record);
        if (payload.length <= 0 || payload.length > MAX_FRAME)
            return CompletableFuture.failedFuture(new IOException("Schematic journal evidence exceeds frame budget"));
        if (pending.incrementAndGet() > MAX_PENDING) {
            pending.decrementAndGet();
            return CompletableFuture.failedFuture(new IOException("Schematic journal writer is saturated"));
        }
        if (queuedBytes.addAndGet(payload.length) > MAX_QUEUED_BYTES) {
            queuedBytes.addAndGet(-payload.length);
            pending.decrementAndGet();
            return CompletableFuture.failedFuture(new IOException("Schematic journal byte budget exhausted"));
        }
        CompletableFuture<Void> result = new CompletableFuture<>();
        queue.add(new Write(payload, result));
        schedule();
        return result;
    }

    private void schedule() {
        if (scheduled.compareAndSet(false, true)) writer.execute(this::writeBatches);
    }

    private void writeBatches() {
        List<Write> batch = new ArrayList<>();
        try {
            while (true) {
                // Coordinate the idle transition with append/close. A queued
                // write can never be stranded by executor shutdown between
                // draining the queue and scheduling another task.
                synchronized (this) {
                    if (queue.isEmpty()) {
                        scheduled.set(false);
                        return;
                    }
                }
                batch.clear();
                int bytes = 0;
                while (bytes < BATCH_BYTES) {
                    Write write = queue.poll();
                    if (write == null) break;
                    batch.add(write);
                    bytes += write.bytes().length + HEADER_BYTES;
                }
                for (Write write : batch) writeFrame(channel, write.bytes());
                // One durable barrier for the whole batch, never one synchronous
                // disk flush per extraction or item entity on the server thread.
                channel.force(true);
                for (Write write : batch) {
                    pending.decrementAndGet();
                    queuedBytes.addAndGet(-write.bytes().length);
                    write.result().complete(null);
                }
                batch.clear();
            }
        } catch (IOException | RuntimeException ex) {
            // Publish failure under the same admission lock before draining
            // accepted tickets. An append cannot slip between failure and drain.
            synchronized (this) {
                failure = ex instanceof IOException io ? io : new IOException("Journal writer failed", ex);
            }
            for (Write write : batch) {
                pending.decrementAndGet();
                queuedBytes.addAndGet(-write.bytes().length);
                write.result().completeExceptionally(failure);
            }
            Write write;
            while ((write = queue.poll()) != null) {
                pending.decrementAndGet();
                queuedBytes.addAndGet(-write.bytes().length);
                write.result().completeExceptionally(failure);
            }
            // No new append can pass healthy() after failure is published.
            scheduled.set(false);
        }
    }

    @Override
    public void close() throws IOException {
        synchronized (this) { closed = true; }
        writer.shutdown();
        try {
            if (!writer.awaitTermination(30, java.util.concurrent.TimeUnit.SECONDS))
                throw new IOException("Schematic journal writer did not drain");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while closing schematic journal", ex);
        } finally {
            channel.close();
        }
        if (failure != null) throw failure;
    }
}
