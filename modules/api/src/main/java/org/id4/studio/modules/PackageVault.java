// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
import org.id4.studio.modules.ProjectionModule.Archive;
import org.id4.studio.modules.ProjectionModule.Target;

/** Persistent, opaque package copies in an app-owned directory. */
public final class PackageVault {
    private static final String LOCAL = "archive.bin";
    private static final String BACKUP = "backup.bin";
    private static final String STAGE_PREFIX = ".stage-";
    private static final Pattern STAGE_NAME = Pattern.compile(
            "\\.stage-[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    private static final int CLEANUP_LIMIT = 64;
    // A fixed set of locks avoids retaining paths for every vault opened in the process.
    private static final ReentrantLock[] LOCKS = new ReentrantLock[32];
    static {
        for (int index = 0; index < LOCKS.length; index++) LOCKS[index] = new ReentrantLock();
    }

    private final Path directory;
    private final ReentrantLock lock;

    /**
     * The caller supplies a trusted, app-private absolute root, with any system
     * aliases resolved before construction. Each target has a separate directory.
     */
    public PackageVault(File root, Target target) {
        Path path = Objects.requireNonNull(root).toPath();
        if (!path.isAbsolute() || !path.equals(path.normalize()) || path.getParent() == null) {
            throw new IllegalArgumentException("Expected an absolute app-private directory");
        }
        directory = path.resolve(Objects.requireNonNull(target).name());
        lock = LOCKS[Math.floorMod(directory.hashCode(), LOCKS.length)];
    }

    /** The caller owns the input stream. A failed import preserves the active copy. */
    public void store(Archive pin, InputStream input) throws IOException {
        Objects.requireNonNull(pin);
        Objects.requireNonNull(input);
        lock.lock();
        try {
            prepareDirectory(true);
            replace(pin, input, directory.resolve(LOCAL));
        } finally {
            lock.unlock();
        }
    }

    public boolean contains(Archive pin) throws IOException {
        return hasCopy(Objects.requireNonNull(pin), LOCAL);
    }

    /** Returns the verified private copy for immediate, read-only inspection. */
    public File verifiedFile(Archive pin) throws IOException {
        if (!contains(pin)) throw new IOException("Package copy is missing or does not match");
        return directory.resolve(LOCAL).toFile();
    }

    @FunctionalInterface
    public interface VerifiedCopyReader<T> {
        T read(File file, boolean fromBackup) throws IOException;
    }

    /**
     * Reads a verified copy under the vault lock. The reader must use the file
     * read-only during the call. Returns null when no permitted copy matches.
     */
    public <T> T readVerifiedCopy(Archive pin, boolean allowBackup, VerifiedCopyReader<T> reader)
            throws IOException {
        Objects.requireNonNull(pin);
        Objects.requireNonNull(reader);
        lock.lock();
        try {
            if (!prepareDirectory(false)) return null;
            Path local = directory.resolve(LOCAL);
            if (matchesCopy(pin, local)) return reader.read(local.toFile(), false);
            Path backup = directory.resolve(BACKUP);
            if (allowBackup && matchesCopy(pin, backup)) return reader.read(backup.toFile(), true);
            return null;
        } finally {
            lock.unlock();
        }
    }

    public void backup(Archive pin) throws IOException {
        copy(Objects.requireNonNull(pin), LOCAL, BACKUP);
    }

    public boolean hasBackup(Archive pin) throws IOException {
        return hasCopy(Objects.requireNonNull(pin), BACKUP);
    }

    public void restore(Archive pin) throws IOException {
        copy(Objects.requireNonNull(pin), BACKUP, LOCAL);
    }

    public void removeLocalCopy() throws IOException {
        lock.lock();
        try {
            if (!prepareDirectory(false)) return;
            Path local = directory.resolve(LOCAL);
            if (regularFile(local) != null) Files.deleteIfExists(local);
        } finally {
            lock.unlock();
        }
    }

    private boolean hasCopy(Archive pin, String name) throws IOException {
        lock.lock();
        try {
            if (!prepareDirectory(false)) return false;
            return matchesCopy(pin, directory.resolve(name));
        } finally {
            lock.unlock();
        }
    }

    private static boolean matchesCopy(Archive pin, Path file) throws IOException {
        BasicFileAttributes attributes = regularFile(file);
        if (attributes == null || attributes.size() != pin.size) return false;
        try (InputStream input = open(file)) {
            return pin.matches(input);
        }
    }

    private void copy(Archive pin, String sourceName, String destinationName) throws IOException {
        lock.lock();
        try {
            if (!prepareDirectory(false)) throw new IOException("Package copy is missing");
            Path source = directory.resolve(sourceName);
            BasicFileAttributes attributes = regularFile(source);
            if (attributes == null || attributes.size() != pin.size) {
                throw new IOException("Package copy is missing or has an unexpected length");
            }
            try (InputStream input = open(source)) {
                replace(pin, input, directory.resolve(destinationName));
            }
        } finally {
            lock.unlock();
        }
    }

    private boolean prepareDirectory(boolean create) throws IOException {
        if (!checkDirectory(directory, create)) return false;
        // A caller-supplied stream may re-enter the vault while its own stage is active.
        if (lock.getHoldCount() == 1) cleanupStages();
        return true;
    }

    private void cleanupStages() {
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            int inspected = 0;
            for (Path entry : entries) {
                if (inspected++ >= CLEANUP_LIMIT) break;
                if (!STAGE_NAME.matcher(entry.getFileName().toString()).matches()) continue;
                try {
                    if (regularFile(entry) != null) Files.deleteIfExists(entry);
                } catch (IOException ignored) {
                    // Skip links and entries that cannot be removed. Retry on the next access.
                }
            }
        } catch (IOException | DirectoryIteratorException ignored) {
            // An inaccessible stage must not make verified copies inaccessible.
        }
    }

    private void replace(Archive pin, InputStream input, Path destination) throws IOException {
        regularFile(destination);
        Path temporary = directory.resolve(STAGE_PREFIX + UUID.randomUUID());
        FileChannel output = FileChannel.open(temporary, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        try {
            try (output) {
                byte[] block = new byte[32768];
                long remaining = pin.size;
                while (remaining > 0) {
                    int count = input.read(block, 0, (int) Math.min(remaining, block.length));
                    if (count < 1 || count > Math.min(remaining, block.length)) {
                        throw new IOException("Unexpected package length");
                    }
                    ByteBuffer buffer = ByteBuffer.wrap(block, 0, count);
                    while (buffer.hasRemaining()) output.write(buffer);
                    remaining -= count;
                }
                if (input.read() != -1) throw new IOException("Unexpected package length");
                output.force(true);
            }
            try (InputStream verified = open(temporary)) {
                if (!pin.matches(verified)) throw new IOException("Package digest does not match");
            }
            checkDirectory(directory, false);
            regularFile(destination);
            // A filesystem without atomic rename must fail rather than risk a partial copy.
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static InputStream open(Path path) throws IOException {
        return Files.newInputStream(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
    }

    private static BasicFileAttributes regularFile(Path file) throws IOException {
        BasicFileAttributes attributes = attributes(file);
        if (attributes != null && (!attributes.isRegularFile() || !file.equals(file.toRealPath()))) {
            throw new IOException("Invalid package file");
        }
        return attributes;
    }

    private static boolean checkDirectory(Path path, boolean create) throws IOException {
        Path parent = path.getParent();
        if (parent != null && !checkDirectory(parent, create)) return false;
        BasicFileAttributes attributes = attributes(path);
        if (attributes == null) {
            if (!create) return false;
            try {
                Files.createDirectory(path);
            } catch (FileAlreadyExistsException ignored) {
                // Another vault may have created the directory.
            }
            attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        }
        if (!attributes.isDirectory() || !path.equals(path.toRealPath())) {
            throw new IOException("Invalid package directory");
        }
        return true;
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException ignored) {
            return null;
        }
    }
}
