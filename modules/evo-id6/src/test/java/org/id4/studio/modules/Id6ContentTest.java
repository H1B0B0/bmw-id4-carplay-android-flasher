// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class Id6ContentTest {
    private static final List<String> ORDER = List.of(
            "Releases/libNbtAad.so", "Releases/NbtAad.xml",
            "Releases/NbtAad_ALL_Images.zip", "Releases/NbtAad_ALL_Texts.zip",
            "Releases/NbtAad.manifest");

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void rejectsUnpinnedArchiveEvenWithTheExpectedEntryNames() throws IOException {
        File archive = folder.newFile("Releases.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive.toPath()))) {
            for (String name : ORDER) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(1);
                zip.closeEntry();
            }
        }
        assertThrows(IOException.class, () -> Id6Content.select(archive));
    }

    @Test
    public void selectsAndPinsTheFivePublishedComponentsInOrder() throws Exception {
        String path = System.getenv("NBT_ID6_ZIP");
        assumeTrue("NBT_ID6_ZIP must point to the reference archive", path != null && !path.isBlank());
        File archive = new File(path);
        List<ComponentTrial.Entry> components = Id6Content.select(archive);
        assertEquals(ORDER, components.stream().map(entry -> entry.name).toList());
        assertEquals(List.of(40, 0, 0, 0, 0), components.stream().map(entry -> entry.machine).toList());
        assertEquals(314_415L, components.stream().mapToLong(entry -> entry.size).sum());

        try (ZipFile zip = new ZipFile(archive)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (ComponentTrial.Entry entry : components) {
                ZipEntry component = zip.getEntry(entry.name);
                assertEquals(entry.size, component.getSize());
                try (InputStream input = zip.getInputStream(component)) {
                    assertEquals(entry.sha256, HexFormat.of().formatHex(digest.digest(input.readAllBytes())));
                }
            }
        }
    }
}
