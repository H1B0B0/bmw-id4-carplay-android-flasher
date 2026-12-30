// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class ClassicInventoryTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void verifiesPublishedArchiveWhenProvided() throws IOException {
        String path = System.getenv("NBT_CLASSIC_ZIP");
        assumeTrue(path != null && !path.isBlank());

        ClassicInventory.Report report = ClassicInventory.inspect(new File(path));

        assertEquals(50, report.files);
        assertEquals(47, report.payloadFiles);
        assertEquals(15_801_224L, report.payloadBytes);
        assertTrue(report.androidAuto);
        assertTrue(report.carPlay);
    }

    @Test
    public void refusesUnpinnedArchiveBeforeParsingItsDirectory() throws Exception {
        File other = fixture("payload/other");

        IOException error = assertThrows(IOException.class, () -> ClassicInventory.inspect(other));
        assertTrue(error.getMessage().contains("digest or length"));
    }

    @Test
    public void verifiesPresenceOfBothPartsOfEachComponent() throws Exception {
        File complete = fixture("README.md", "payload/plugin/NbtAndroidAuto.manifest",
                "payload/slot/libNbtAndroidAutoMain.so", "payload/slot/nbt_carplay",
                "payload/rt/carplay.oem-icon.png");
        File partial = fixture("payload/slot/libNbtAndroidAutoMain.so",
                "payload/rt/carplay.oem-icon.png");

        ClassicInventory.Report report = ClassicInventory.inspect(complete, pin(complete));
        assertEquals(5, report.files);
        assertEquals(4, report.payloadFiles);
        assertEquals(12L, report.payloadBytes);
        assertTrue(report.androidAuto);
        assertTrue(report.carPlay);

        ClassicInventory.Report missing = ClassicInventory.inspect(partial, pin(partial));
        assertFalse(missing.androidAuto);
        assertFalse(missing.carPlay);
    }

    @Test
    public void rejectsTraversalAndAlternativeSeparators() throws Exception {
        for (String name : new String[] {"payload/../outside", "payload//empty", "payload\\entry",
                "payload/name:stream"}) {
            rejectFixture(name);
        }
    }

    @Test
    public void rejectsDuplicateEntriesWithCaseInsensitiveNames() throws Exception {
        rejectFixture("payload/file", "payload/File");
        rejectFixture("payload/item/", "payload/item");
    }

    @Test
    public void rejectsFilesUsedAsDirectories() throws Exception {
        rejectFixture("payload/folder", "payload/FOLDER/entry");
    }

    @Test
    public void acceptsArchiveWithExplicitDirectoryEntries() throws Exception {
        File archive = fixture("", "payload/", "payload/rt/", "payload/rt/data");

        ClassicInventory.Report report = ClassicInventory.inspect(archive, pin(archive));
        assertEquals(1, report.files);
        assertEquals(1, report.payloadFiles);
        assertEquals(3L, report.payloadBytes);
    }

    private void rejectFixture(String... paths) throws Exception {
        File archive = fixture(paths);

        IOException error = assertThrows(IOException.class,
                () -> ClassicInventory.inspect(archive, pin(archive)));
        assertEquals("Invalid Classic NBT ZIP directory", error.getMessage());
    }

    private File fixture(String... paths) throws IOException {
        File archive = temp.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive.toPath()))) {
            for (String path : paths) {
                ZipEntry entry = new ZipEntry("fixture/" + path);
                zip.putNextEntry(entry);
                if (!entry.isDirectory()) zip.write(new byte[] {1, 2, 3});
                zip.closeEntry();
            }
        }
        return archive;
    }

    private static ProjectionModule.Archive pin(File archive) throws Exception {
        byte[] bytes = Files.readAllBytes(archive.toPath());
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        return new ProjectionModule.Archive("fixture.zip", bytes.length,
                HexFormat.of().formatHex(digest));
    }
}
