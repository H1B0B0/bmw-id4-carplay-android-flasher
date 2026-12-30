// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.id4.studio.modules.ProjectionModule.Archive;

/** Two app-private copies of an opaque package and an atomic selection journal. */
public final class ClassicSlots {
    public static final long HEALTH_WINDOW_MILLIS = 120_000L;
    private static final String JOURNAL = "selection.bin";
    private static final int MAGIC = 0x43534c31;
    private static final int CHECKSUM_BYTES = 32;
    private static final int MAX_JOURNAL_BYTES = 768;

    public enum Slot {
        A("slot-a.bin"), B("slot-b.bin");

        private final String filename;

        Slot(String filename) {
            this.filename = filename;
        }

        private Slot other() {
            return this == A ? B : A;
        }
    }

    /** The caller consumes the verified copy read-only. A non-null attempt requires a health report. */
    public static final class Selection {
        public final Slot slot;
        public final Archive archive;
        public final Path packageFile;
        public final UUID attempt;
        public final long deadlineMillis;

        private Selection(Version version, Path packageFile, Trial trial) {
            slot = version.slot;
            archive = version.archive;
            this.packageFile = packageFile;
            attempt = trial == null ? null : trial.attempt;
            deadlineMillis = trial == null ? 0 : trial.deadlineMillis;
        }
    }

    private final Path directory;
    private final Clock clock;

    /** The caller owns the directory. All instances sharing it must use the same time basis. */
    public ClassicSlots(Path appPrivateDirectory, Clock clock) {
        directory = Objects.requireNonNull(appPrivateDirectory).toAbsolutePath().normalize();
        this.clock = Objects.requireNonNull(clock);
    }

    /** Seeds the first verified version in a dedicated directory. */
    public Selection initialize(Path source, Archive pin) throws IOException {
        Objects.requireNonNull(source);
        Objects.requireNonNull(pin);
        Files.createDirectories(directory);
        return locked(() -> {
            if (exists(directory.resolve(JOURNAL)) || exists(slotFile(Slot.B))) {
                throw new IOException("Slot store is already initialized or its journal is missing");
            }
            Version initial = new Version(Slot.A, pin);
            if (exists(slotFile(Slot.A))) {
                requireVerified(initial);
            } else {
                install(source, initial);
            }
            State state = new State(initial, null);
            commit(state);
            return selection(state);
        });
    }

    /** Installs a verified candidate in the inactive slot and starts its health window. */
    public Selection activate(Path source, Archive pin) throws IOException {
        Objects.requireNonNull(source);
        Objects.requireNonNull(pin);
        return locked(() -> {
            State state = reconcile();
            if (state.trial != null) {
                throw new IllegalStateException("A health trial is already pending");
            }
            if (state.stable.archive.sha256.equals(pin.sha256)) {
                throw new IllegalArgumentException("The selected package already has this digest");
            }
            Version candidate = new Version(state.stable.slot.other(), pin);
            install(source, candidate);
            Trial trial = new Trial(candidate, UUID.randomUUID(),
                    Math.addExact(clock.millis(), HEALTH_WINDOW_MILLIS));
            State next = new State(state.stable, trial);
            commit(next);
            return selection(next);
        });
    }

    /** Reopens the selection and rolls back an expired or damaged candidate before returning. */
    public Selection current() throws IOException {
        return locked(() -> selection(reconcile()));
    }

    /** Resolves the matching trial. Each report is tied to a single activation attempt. */
    public Selection reportHealth(UUID attempt, boolean healthy) throws IOException {
        Objects.requireNonNull(attempt);
        return locked(() -> {
            State state = reconcile();
            if (state.trial == null || !state.trial.attempt.equals(attempt)) {
                throw new IllegalStateException("The reported health trial is no longer pending");
            }
            State next = new State(healthy ? state.trial.candidate : state.stable, null);
            commit(next);
            return selection(next);
        });
    }

    private State reconcile() throws IOException {
        State state = readState();
        requireVerified(state.stable);
        if (state.trial != null && !eligible(state.trial)) {
            state = new State(state.stable, null);
            commit(state);
        }
        return state;
    }

    private boolean eligible(Trial trial) throws IOException {
        if (clock.millis() >= trial.deadlineMillis) return false;
        return matches(slotFile(trial.candidate.slot), trial.candidate.archive)
                && clock.millis() < trial.deadlineMillis;
    }

    private Selection selection(State state) {
        Version version = state.trial == null ? state.stable : state.trial.candidate;
        return new Selection(version, slotFile(version.slot), state.trial);
    }

    private void requireVerified(Version version) throws IOException {
        if (!matches(slotFile(version.slot), version.archive)) {
            throw new IOException("Stable package is missing or damaged: " + version.slot);
        }
    }

    private void install(Path source, Version version) throws IOException {
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Expected a regular local package");
        }
        Path temporary = directory.resolve("package.tmp");
        Files.deleteIfExists(temporary);
        try {
            try (InputStream input = openInput(source);
                    FileChannel output = createStage(temporary)) {
                byte[] block = new byte[32768];
                long remaining = version.archive.size;
                while (remaining > 0) {
                    int count = input.read(block, 0, (int) Math.min(remaining, block.length));
                    if (count < 1) throw new IOException("Unexpected package length");
                    writeFully(output, ByteBuffer.wrap(block, 0, count));
                    remaining -= count;
                }
                if (input.read() != -1) throw new IOException("Unexpected package length");
                output.force(true);
            }
            if (!matches(temporary, version.archive)) throw new IOException("Package digest mismatch");
            replace(temporary, slotFile(version.slot));
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private State readState() throws IOException {
        Path journal = directory.resolve(JOURNAL);
        if (!Files.isRegularFile(journal, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Missing or invalid slot journal");
        }
        ByteBuffer bytes = ByteBuffer.allocate(MAX_JOURNAL_BYTES + 1);
        try (FileChannel input = FileChannel.open(journal, StandardOpenOption.READ,
                LinkOption.NOFOLLOW_LINKS)) {
            while (bytes.hasRemaining() && input.read(bytes) >= 0) {
                // Read at most one byte past the maximum supported journal size.
            }
        }
        int size = bytes.position();
        if (size <= CHECKSUM_BYTES || size > MAX_JOURNAL_BYTES) {
            throw new IOException("Invalid slot journal length");
        }
        int payloadSize = size - CHECKSUM_BYTES;
        byte[] checksum = new byte[CHECKSUM_BYTES];
        // Avoid covariant ByteBuffer cursor methods on older Android runtimes.
        System.arraycopy(bytes.array(), payloadSize, checksum, 0, CHECKSUM_BYTES);
        if (!MessageDigest.isEqual(checksum, checksum(bytes.array(), payloadSize))) {
            throw new IOException("Slot journal checksum mismatch");
        }
        try (DataInputStream input = new DataInputStream(
                new ByteArrayInputStream(bytes.array(), 0, payloadSize))) {
            if (input.readInt() != MAGIC) throw new IOException("Unknown slot journal format");
            int stableSlot = input.readUnsignedByte();
            if (stableSlot > 1) throw new IOException("Invalid stable slot");
            Slot stable = stableSlot == 0 ? Slot.A : Slot.B;
            Version verified = new Version(stable, readArchive(input));
            int trialPresent = input.readUnsignedByte();
            if (trialPresent > 1) throw new IOException("Invalid trial status");
            Trial trial = null;
            if (trialPresent == 1) {
                Version candidate = new Version(stable.other(), readArchive(input));
                UUID attempt = new UUID(input.readLong(), input.readLong());
                trial = new Trial(candidate, attempt, input.readLong());
                if (verified.archive.sha256.equals(candidate.archive.sha256)) {
                    throw new IOException("Duplicate versions in slot journal");
                }
            }
            if (input.read() != -1) throw new IOException("Unexpected data in slot journal");
            return new State(verified, trial);
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid package metadata in slot journal", error);
        }
    }

    private void commit(State state) throws IOException {
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(payload)) {
            output.writeInt(MAGIC);
            output.writeByte(state.stable.slot == Slot.A ? 0 : 1);
            writeArchive(output, state.stable.archive);
            output.writeBoolean(state.trial != null);
            if (state.trial != null) {
                writeArchive(output, state.trial.candidate.archive);
                output.writeLong(state.trial.attempt.getMostSignificantBits());
                output.writeLong(state.trial.attempt.getLeastSignificantBits());
                output.writeLong(state.trial.deadlineMillis);
            }
        }
        byte[] contents = payload.toByteArray();
        Path temporary = directory.resolve("selection.tmp");
        Files.deleteIfExists(temporary);
        try {
            try (FileChannel output = createStage(temporary)) {
                writeFully(output, ByteBuffer.wrap(contents));
                writeFully(output, ByteBuffer.wrap(checksum(contents, contents.length)));
                output.force(true);
            }
            replace(temporary, directory.resolve(JOURNAL));
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void replace(Path temporary, Path destination) throws IOException {
        Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        // The Windows file provider cannot open a directory as a FileChannel.
        if (File.separatorChar != '\\') {
            try (FileChannel parent = FileChannel.open(directory, StandardOpenOption.READ)) {
                parent.force(true);
            }
        }
    }

    private <T> T locked(StoreOperation<T> operation) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Missing or invalid app-private slot directory");
        }
        Path lockFile = directory.resolve("store.lock");
        try (FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                FileLock lock = channel.tryLock()) {
            if (lock == null) throw new IOException("Slot store is busy");
            return operation.run();
        } catch (OverlappingFileLockException error) {
            throw new IOException("Slot store is busy", error);
        }
    }

    private Path slotFile(Slot slot) {
        return directory.resolve(slot.filename);
    }

    private static boolean exists(Path file) throws IOException {
        try {
            Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return true;
        } catch (NoSuchFileException missing) {
            return false;
        }
    }

    private static boolean matches(Path file, Archive pin) throws IOException {
        try {
            BasicFileAttributes attributes = Files.readAttributes(
                    file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile() || attributes.size() != pin.size) return false;
            try (InputStream input = openInput(file)) {
                return pin.matches(input);
            }
        } catch (NoSuchFileException missing) {
            return false;
        }
    }

    private static FileChannel createStage(Path temporary) throws IOException {
        return FileChannel.open(temporary, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
    }

    private static InputStream openInput(Path file) throws IOException {
        return Files.newInputStream(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
    }

    private static void writeFully(FileChannel target, ByteBuffer bytes) throws IOException {
        while (bytes.hasRemaining()) target.write(bytes);
    }

    private static Archive readArchive(DataInputStream input) throws IOException {
        return new Archive(input.readUTF(), input.readLong(), input.readUTF());
    }

    private static void writeArchive(DataOutputStream output, Archive archive) throws IOException {
        output.writeUTF(archive.filename);
        output.writeLong(archive.size);
        output.writeUTF(archive.sha256);
    }

    private static byte[] checksum(byte[] bytes, int length) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(bytes, 0, length);
            return digest.digest();
        } catch (NoSuchAlgorithmException error) {
            throw new AssertionError(error);
        }
    }

    private interface StoreOperation<T> {
        T run() throws IOException;
    }

    private static final class Version {
        private final Slot slot;
        private final Archive archive;

        private Version(Slot slot, Archive archive) {
            this.slot = slot;
            this.archive = archive;
        }
    }

    private static final class Trial {
        private final Version candidate;
        private final UUID attempt;
        private final long deadlineMillis;

        private Trial(Version candidate, UUID attempt, long deadlineMillis) {
            this.candidate = candidate;
            this.attempt = attempt;
            this.deadlineMillis = deadlineMillis;
        }
    }

    private static final class State {
        private final Version stable;
        private final Trial trial;

        private State(Version stable, Trial trial) {
            this.stable = stable;
            this.trial = trial;
        }
    }
}
