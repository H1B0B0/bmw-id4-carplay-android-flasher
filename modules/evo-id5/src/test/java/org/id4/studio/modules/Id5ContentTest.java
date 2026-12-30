// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipFile;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class Id5ContentTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void selectsOnlyTheStandardMenuInOrderFromThePinnedArchive() throws Exception {
        String path = System.getenv("NBT_ID5_ZIP");
        assumeTrue(path != null && !path.isBlank());
        File archive = new File(path);
        String directory = "nbtevo-carplay-advanced/plugin/";
        List<ComponentTrial.Entry> entries = Id5Content.select(archive);
        assertEquals(List.of(directory + "libCarPlayMenu.so",
                        directory + "CarPlayMenu.xml",
                        directory + "CarPlayMenu_ALL_Images.zip",
                        directory + "CarPlayMenu_ALL_Texts.zip",
                        directory + "CarPlayMenu.manifest"),
                entries.stream().map(entry -> entry.name).toList());
        assertEquals(List.of(40, 0, 0, 0, 0), entries.stream().map(entry -> entry.machine).toList());
        assertEquals(212_840L, entries.stream().mapToLong(entry -> entry.size).sum());

        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        try (ZipFile zip = new ZipFile(archive)) {
            for (ComponentTrial.Entry entry : entries) {
                try (var input = zip.getInputStream(zip.getEntry(entry.name))) {
                    byte[] content = input.readAllBytes();
                    assertEquals(entry.name, entry.size, content.length);
                    assertEquals(entry.name, entry.sha256, HexFormat.of().formatHex(sha256.digest(content)));
                }
            }
        }
    }

    @Test
    public void rejectsAnUnpinnedArchive() throws IOException {
        File invalid = temp.newFile("nbtevo-carplay-advanced.zip");
        assertThrows(IOException.class, () -> Id5Content.select(invalid));
    }
}
