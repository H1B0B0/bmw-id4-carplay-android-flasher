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

/** Counts and recognizes the pinned CarPlay enhancement project using ZIP metadata. */
public final class Id5Inventory {
    private static final String ROOT = "nbtevo-carplay-advanced";
    private static final long MAX_ENTRY_BYTES = 1L << 20;
    private static final long MAX_TOTAL_BYTES = 4L << 20;
    private static final Set<String> REQUIRED = Set.of("LICENSE", "NOTICE", "README.md",
            "plugin/CarPlayMenu.manifest", "plugin/CarPlayMenu.xml", "plugin/libCarPlayMenu.so",
            "plugin/libCarPlayMenu-hud.so", "src/cpm.cpp");

    private Id5Inventory() {}

    /** The caller keeps the archive stable for the duration of this check. */
    public static int inspect(File archive) throws IOException {
        return inspect(archive, new EvoId5Module().archive());
    }

    static int inspect(File archive, ProjectionModule.Archive pin) throws IOException {
        try (InputStream input = Files.newInputStream(archive.toPath())) {
            if (!pin.matches(input)) {
                throw new IOException("ID5 ZIP differs from the reference");
            }
        }
        try (ZipFile zip = new ZipFile(archive)) {
            return countFiles(zip);
        } catch (IOException | IllegalArgumentException e) {
            throw new IOException("Invalid ID5 ZIP directory");
        }
    }

    private static int countFiles(ZipFile zip) throws IOException {
        if (zip.size() < REQUIRED.size() || zip.size() > 128) {
            throw new IOException("Unexpected entry count");
        }
        Set<String> names = new HashSet<>();
        Set<String> files = new HashSet<>();
        Set<String> components = new HashSet<>();
        long totalBytes = 0;
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = checkedPath(entry);
            String folded = name.toLowerCase(Locale.ROOT);
            long size = entry.getSize();
            if (!names.add(folded) || size < 0 || size > MAX_ENTRY_BYTES
                    || (entry.isDirectory() && size != 0)) {
                throw new IOException("Unexpected entry");
            }
            if (entry.isDirectory()) continue;
            files.add(folded);
            totalBytes += size;
            if (totalBytes > MAX_TOTAL_BYTES) {
                throw new IOException("Unexpected archive expansion");
            }
            String relative = name.substring(ROOT.length() + 1);
            if (size > 0 && REQUIRED.contains(relative)) components.add(relative);
        }
        for (String name : names) {
            for (int end = name.lastIndexOf('/'); end >= 0; end = name.lastIndexOf('/', end - 1)) {
                if (files.contains(name.substring(0, end))) {
                    throw new IOException("Entry has a file as an ancestor");
                }
            }
        }
        if (!components.equals(REQUIRED)) throw new IOException("Missing project components");
        return files.size();
    }

    private static String checkedPath(ZipEntry entry) throws IOException {
        String name = entry.getName();
        if (entry.isDirectory()) name = name.substring(0, name.length() - 1);
        boolean rootDirectory = entry.isDirectory() && name.equals(ROOT);
        if (name.length() > 256 || !name.matches("[A-Za-z0-9._/-]+")
                || (!rootDirectory && !name.startsWith(ROOT + "/"))) {
            throw new IOException("Unexpected entry path");
        }
        for (String part : name.split("/", -1)) {
            if (part.isEmpty() || part.endsWith(".") || part.matches(
                    "(?i)(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\\..*)?")) {
                throw new IOException("Unsafe entry path");
            }
        }
        return name;
    }
}
