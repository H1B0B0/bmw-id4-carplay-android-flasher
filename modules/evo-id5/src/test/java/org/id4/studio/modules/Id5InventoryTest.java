// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class Id5InventoryTest {
    private static final String ROOT = "nbtevo-carplay-advanced/";
    private static final List<String> COMPONENTS = List.of(
            "LICENSE", "NOTICE", "README.md",
            "plugin/CarPlayMenu.manifest", "plugin/CarPlayMenu.xml", "plugin/libCarPlayMenu.so",
            "plugin/libCarPlayMenu-hud.so", "src/cpm.cpp");

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void verifiesStructureOnlyForThePinnedFile() throws Exception {
        File archive = zip(COMPONENTS);
        assertEquals(COMPONENTS.size(), Id5Inventory.inspect(archive, pin(archive)));
        assertThrows(IOException.class, () -> Id5Inventory.inspect(archive));
    }

    @Test
    public void rejectsUnsafeUnexpectedOrMissingEntriesEvenWithMatchingDigest() throws Exception {
        for (String invalidName : List.of("../escaped", "license", "extra/file/../payload", "AUX.txt", "plugin/CarPlayMenu.manifest/child")) {
            List<String> entries = new ArrayList<>(COMPONENTS);
            entries.set(entries.size() - 1, invalidName);
            File archive = zip(entries);
            assertThrows(IOException.class, () -> Id5Inventory.inspect(archive, pin(archive)));
        }
        File missing = zip(COMPONENTS.subList(1, COMPONENTS.size()));
        assertThrows(IOException.class, () -> Id5Inventory.inspect(missing, pin(missing)));
    }

    @Test
    public void verifiesOfficialArchiveWhenProvided() throws Exception {
        String path = System.getenv("NBT_ID5_ZIP");
        if (path == null || path.isBlank()) return;
        assertEquals(92, Id5Inventory.inspect(new File(path)));
    }

    private File zip(List<String> entries) throws IOException {
        File archive = File.createTempFile("metadata-", ".zip", folder.getRoot());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive.toPath()))) {
            for (String name : entries) {
                zip.putNextEntry(new ZipEntry(ROOT + name));
                zip.write(1);
                zip.closeEntry();
            }
        }
        return archive;
    }

    private static ProjectionModule.Archive pin(File archive) throws Exception {
        byte[] bytes = Files.readAllBytes(archive.toPath());
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        return new ProjectionModule.Archive("fixture.zip", bytes.length, digest);
    }
}
