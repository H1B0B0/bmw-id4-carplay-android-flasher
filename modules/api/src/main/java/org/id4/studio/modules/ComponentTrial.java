// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.id4.studio.modules.ProjectionModule.Archive;

/** App-private copy and recovery exercise. ZIP names are never resolved on the filesystem. */
public final class ComponentTrial {
    private static final long LIMIT = 32L * 1024 * 1024;
    private static final int HEADER = 52;

    private ComponentTrial() {}

    public static final class Entry {
        public final String name;
        public final long size;
        public final String sha256;
        public final int machine;

        public Entry(String name, long size, String sha256, int machine) {
            this.name = name;
            this.size = size;
            this.sha256 = sha256;
            this.machine = machine;
        }
    }

    public static final class Report {
        public final int files;
        public final long bytes;
        public final int nativeFiles;
        public final int machine;
        public final String sha256;

        private Report(int files, long bytes, int nativeFiles, int machine, String sha256) {
            this.files = files;
            this.bytes = bytes;
            this.nativeFiles = nativeFiles;
            this.machine = machine;
            this.sha256 = sha256;
        }
    }

    /** The caller supplies its private cache and a plan selected by the pinned profile module. */
    public static Report run(File cacheDir, File archive, Archive pin, List<Entry> plan) throws IOException {
        ensure(plan != null && !plan.isEmpty() && plan.size() <= 32);
        List<Entry> items = new ArrayList<>(plan);
        long total = 0;
        int nativeCount = 0;
        int architecture = 0;
        Set<String> names = new HashSet<>();
        for (Entry entry : items) {
            ensure(entry != null && entry.name != null && entry.name.length() <= 256
                    && entry.name.matches("[A-Za-z0-9._/-]+")
                    && names.add(entry.name.toLowerCase(Locale.ROOT)));
            for (String part : entry.name.split("/", -1)) ensure(!part.isEmpty() && !part.endsWith("."));
            ensure(entry.sha256 != null && entry.sha256.matches("[0-9a-f]{64}")
                    && entry.size > 0 && entry.size <= LIMIT - total);
            total += entry.size;
            if (entry.machine != 0) {
                ensure((entry.machine == 3 || entry.machine == 40)
                        && (architecture == 0 || architecture == entry.machine));
                architecture = entry.machine;
                nativeCount++;
            }
        }
        ensure(nativeCount > 0 && Files.isDirectory(cacheDir.toPath(), LinkOption.NOFOLLOW_LINKS));
        ensure(cacheDir.getUsableSpace() >= total * 2 + 1024 * 1024);
        ensure(Files.isRegularFile(archive.toPath(), LinkOption.NOFOLLOW_LINKS));
        try (InputStream input = Files.newInputStream(archive.toPath())) {
            ensure(pin.matches(input));
        }

        // Two opaque streams on one device, never unpacked as runnable files.
        Path directory = Files.createTempDirectory(cacheDir.toPath(), "components-");
        Path copy = directory.resolve("trial.bin");
        Path backup = directory.resolve("backup.bin");
        try {
            MessageDigest contents = digest();
            try (ZipFile zip = new ZipFile(archive);
                 OutputStream out = new BufferedOutputStream(Files.newOutputStream(copy, StandardOpenOption.CREATE_NEW))) {
                for (Entry entry : items) {
                    ZipEntry source = zip.getEntry(entry.name);
                    ensure(source != null && !source.isDirectory() && source.getSize() == entry.size);
                    try (InputStream input = zip.getInputStream(source)) {
                        checkItem(input, entry, contents, out);
                        ensure(input.read() == -1);
                    }
                }
            }
            String expected = hex(contents.digest());
            verify(copy, items, expected);
            Files.copy(copy, backup);
            verify(backup, items, expected);
            Files.delete(copy);
            Files.move(backup, copy, StandardCopyOption.ATOMIC_MOVE);
            verify(copy, items, expected);
            return new Report(items.size(), total, nativeCount, architecture, expected);
        } finally {
            try {
                Files.deleteIfExists(copy);
            } finally {
                try { Files.deleteIfExists(backup); }
                finally { Files.deleteIfExists(directory); }
            }
        }
    }

    private static void verify(Path file, List<Entry> items, String expected) throws IOException {
        ensure(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS));
        MessageDigest contents = digest();
        try (InputStream input = new BufferedInputStream(Files.newInputStream(file))) {
            for (Entry entry : items) checkItem(input, entry, contents, null);
            ensure(input.read() == -1 && expected.equals(hex(contents.digest())));
        }
    }

    static void checkItem(InputStream input, Entry entry, MessageDigest all, OutputStream out)
            throws IOException {
        MessageDigest current = digest();
        byte[] buffer = new byte[32768];
        byte[] prefix = new byte[HEADER];
        int used = 0;
        long remaining = entry.size;
        while (remaining > 0) {
            int read = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            ensure(read > 0);
            int headerBytes = Math.min(read, HEADER - used);
            System.arraycopy(buffer, 0, prefix, used, headerBytes);
            used += headerBytes;
            current.update(buffer, 0, read);
            if (all != null) all.update(buffer, 0, read);
            if (out != null) out.write(buffer, 0, read);
            remaining -= read;
        }
        ensure(hex(current.digest()).equals(entry.sha256));
        boolean elf = used >= 4 && prefix[0] == 127 && prefix[1] == 'E' && prefix[2] == 'L' && prefix[3] == 'F';
        ensure(elf == (entry.machine != 0));
        if (elf) {
            ByteBuffer h = ByteBuffer.wrap(prefix).order(ByteOrder.LITTLE_ENDIAN);
            ensure(used == HEADER && prefix[4] == 1 && prefix[5] == 1 && prefix[6] == 1
                    && (h.getShort(16) == 2 || h.getShort(16) == 3)
                    && h.getShort(18) == entry.machine && h.getInt(20) == 1 && h.getShort(40) == HEADER);
        }
    }

    static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    static String hex(byte[] value) {
        char[] digits = "0123456789abcdef".toCharArray();
        StringBuilder text = new StringBuilder(64);
        for (byte b : value) text.append(digits[(b & 255) >>> 4]).append(digits[b & 15]);
        return text.toString();
    }

    private static void ensure(boolean valid) throws IOException {
        if (!valid) throw new IOException("Local component trial unavailable");
    }
}
