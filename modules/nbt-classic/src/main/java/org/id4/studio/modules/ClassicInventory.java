// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Counts files and recognizes components using the central directory of the pinned ZIP. */
public final class ClassicInventory {
    private static final int MAX_ENTRIES = 256;
    private static final long MAX_ENTRY_BYTES = 16L * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 64L * 1024 * 1024;
    private static final String AUTO_MANIFEST = "payload/plugin/NbtAndroidAuto.manifest";
    private static final String AUTO_BINARY = "payload/slot/libNbtAndroidAutoMain.so";
    private static final String CARPLAY_BINARY = "payload/slot/nbt_carplay";
    private static final String CARPLAY_ICON = "payload/rt/carplay.oem-icon.png";

    private ClassicInventory() {}

    public static final class Report {
        /** Regular ZIP entries, including files outside payload. */
        public final int files;
        public final int payloadFiles;
        /** Sum of the declared uncompressed sizes under payload. */
        public final long payloadBytes;
        public final boolean androidAuto;
        public final boolean carPlay;

        private Report(int files, int payloadFiles, long payloadBytes, boolean androidAuto,
                boolean carPlay) {
            this.files = files;
            this.payloadFiles = payloadFiles;
            this.payloadBytes = payloadBytes;
            this.androidAuto = androidAuto;
            this.carPlay = carPlay;
        }
    }

    /** The caller keeps the local archive stable for the duration of this check. */
    public static Report inspect(File archive) throws IOException {
        return inspect(archive, new NbtClassicModule().archive());
    }

    static Report inspect(File archive, ProjectionModule.Archive pin) throws IOException {
        try (InputStream input = Files.newInputStream(archive.toPath())) {
            if (!pin.matches(input)) {
                throw new IOException("Classic NBT ZIP digest or length differs from the reference");
            }
        }
        try (ZipFile zip = new ZipFile(archive)) {
            return inspectDirectory(zip, pin.filename.substring(0, pin.filename.length() - 4));
        } catch (IOException | IllegalArgumentException e) {
            // ZIP format errors can contain entry names. Keep the report limited to aggregates.
            throw new IOException("Invalid Classic NBT ZIP directory");
        }
    }

    private static Report inspectDirectory(ZipFile zip, String root) throws IOException {
        if (zip.size() < 1 || zip.size() > MAX_ENTRIES) {
            throw new IOException("Unexpected entry count");
        }
        Set<String> names = new HashSet<>();
        Set<String> files = new HashSet<>();
        Set<String> components = new HashSet<>();
        int payloadFiles = 0;
        long payloadBytes = 0;
        long totalBytes = 0;
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = checkedPath(entry, root);
            String folded = name.toLowerCase(Locale.ROOT);
            if (!names.add(folded)) {
                throw new IOException("Duplicate entry");
            }
            long size = entry.getSize();
            if (size < 0 || size > MAX_ENTRY_BYTES || (entry.isDirectory() && size != 0)) {
                throw new IOException("Unexpected entry size");
            }
            if (entry.isDirectory()) continue;
            files.add(folded);
            totalBytes += size;
            if (totalBytes > MAX_TOTAL_BYTES) {
                throw new IOException("Unexpected archive expansion");
            }
            String relative = name.substring(root.length() + 1);
            if (relative.startsWith("payload/")) {
                ++payloadFiles;
                payloadBytes += size;
                if (size > 0) components.add(relative);
            }
        }
        for (String name : names) {
            for (int end = name.lastIndexOf('/'); end >= 0; end = name.lastIndexOf('/', end - 1)) {
                if (files.contains(name.substring(0, end))) {
                    throw new IOException("Entry has a file as an ancestor");
                }
            }
        }
        if (payloadFiles == 0) {
            throw new IOException("Missing payload files");
        }
        return new Report(files.size(), payloadFiles, payloadBytes,
                components.contains(AUTO_MANIFEST) && components.contains(AUTO_BINARY),
                components.contains(CARPLAY_BINARY) && components.contains(CARPLAY_ICON));
    }

    private static String checkedPath(ZipEntry entry, String root) throws IOException {
        String name = entry.getName();
        if (entry.isDirectory()) name = name.substring(0, name.length() - 1);
        boolean rootDirectory = entry.isDirectory() && name.equals(root);
        if (name.length() > 256 || !name.matches("[A-Za-z0-9._/-]+")
                || (!rootDirectory && !name.startsWith(root + "/"))) {
            throw new IOException("Unexpected entry path");
        }
        for (String part : name.split("/", -1)) {
            if (part.isEmpty() || part.endsWith(".")) {
                throw new IOException("Unsafe entry path");
            }
        }
        return name;
    }
}
