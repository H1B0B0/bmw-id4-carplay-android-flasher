// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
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
import org.id4.studio.modules.ProjectionModule.Archive;
import org.id4.studio.modules.ProjectionModule.Target;

/** Persistent, opaque package copies in an app-owned directory. */
public final class PackageVault {
    private static final String LOCAL = "archive.bin";
    private static final String BACKUP = "backup.bin";
    private final Path directory;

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
    }

    /** The caller owns the input stream. A failed import preserves the active copy. */
    public synchronized void store(Archive pin, InputStream input) throws IOException {
        Objects.requireNonNull(pin);
        Objects.requireNonNull(input);
        checkDirectory(directory, true);
        replace(pin, input, directory.resolve(LOCAL));
    }

    public synchronized boolean contains(Archive pin) throws IOException {
        return hasCopy(Objects.requireNonNull(pin), LOCAL);
    }

    /** Returns the verified private copy for immediate, read-only inspection. */
    public synchronized File verifiedFile(Archive pin) throws IOException {
        if (!contains(pin)) throw new IOException("Package copy is missing or does not match");
        return directory.resolve(LOCAL).toFile();
    }

    public synchronized void backup(Archive pin) throws IOException {
        copy(Objects.requireNonNull(pin), LOCAL, BACKUP);
    }

    public synchronized boolean hasBackup(Archive pin) throws IOException {
        return hasCopy(Objects.requireNonNull(pin), BACKUP);
    }

    public synchronized void restore(Archive pin) throws IOException {
        copy(Objects.requireNonNull(pin), BACKUP, LOCAL);
    }

    public synchronized void removeLocalCopy() throws IOException {
        if (!checkDirectory(directory, false)) return;
        Path local = directory.resolve(LOCAL);
        if (regularFile(local) != null) Files.deleteIfExists(local);
    }

    private boolean hasCopy(Archive pin, String name) throws IOException {
        if (!checkDirectory(directory, false)) return false;
        Path file = directory.resolve(name);
        BasicFileAttributes attributes = regularFile(file);
        if (attributes == null || attributes.size() != pin.size) return false;
        try (InputStream input = open(file)) {
            return pin.matches(input);
        }
    }

    private void copy(Archive pin, String sourceName, String destinationName) throws IOException {
        if (!checkDirectory(directory, false)) throw new IOException("Package copy is missing");
        Path source = directory.resolve(sourceName);
        BasicFileAttributes attributes = regularFile(source);
        if (attributes == null || attributes.size() != pin.size) {
            throw new IOException("Package copy is missing or has an unexpected length");
        }
        try (InputStream input = open(source)) {
            replace(pin, input, directory.resolve(destinationName));
        }
    }

    private void replace(Archive pin, InputStream input, Path destination) throws IOException {
        regularFile(destination);
        Path temporary = directory.resolve(".stage-" + UUID.randomUUID());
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
