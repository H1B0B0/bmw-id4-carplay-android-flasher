// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Verifies the pinned NBT-AAD plugin ZIP using central directory metadata. */
public final class Id6Inventory {
    private static final Set<String> COMPONENTS = Set.of(
            "Releases/NbtAad.manifest", "Releases/NbtAad.xml",
            "Releases/NbtAad_ALL_Images.zip", "Releases/NbtAad_ALL_Texts.zip",
            "Releases/libNbtAad.so");

    private Id6Inventory() {}

    /** The caller keeps the archive stable for the duration of this check. */
    public static int inspect(File archive) throws IOException {
        return inspect(archive, new EvoId6Module().archive());
    }

    static int inspect(File archive, ProjectionModule.Archive pin) throws IOException {
        try (InputStream input = Files.newInputStream(archive.toPath())) {
            if (!pin.matches(input)) {
                throw new IOException("ID6 ZIP differs from the reference");
            }
        }
        try (ZipFile zip = new ZipFile(archive)) {
            if (zip.size() != COMPONENTS.size()) throw new IOException("Unexpected entry count");
            Set<String> found = new HashSet<>();
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                long size = entry.getSize();
                if (!COMPONENTS.contains(name) || !found.add(name)
                        || size <= 0 || size > (1L << 20)) {
                    throw new IOException("Unexpected plugin entry");
                }
            }
            return found.size();
        } catch (IOException | IllegalArgumentException e) {
            throw new IOException("Invalid ID6 ZIP directory");
        }
    }
}
