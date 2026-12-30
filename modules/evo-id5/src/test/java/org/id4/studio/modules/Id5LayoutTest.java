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
import org.junit.Test;

public final class Id5LayoutTest {
    private static final String DIRECTORY = "Plugins/CarPlayMenu/";
    private static final List<String> PATHS = List.of(
            DIRECTORY + "libCarPlayMenu.so", DIRECTORY + "CarPlayMenu.xml",
            DIRECTORY + "CarPlayMenu_ALL_Images.zip", DIRECTORY + "CarPlayMenu_ALL_Texts.zip",
            DIRECTORY + "CarPlayMenu.manifest");

    @Test
    public void pinsBothMenuVariantsWithTheSameApplicationPaths() throws Exception {
        File archive = localArchive("NBT_ID5_ZIP");
        List<ComponentTrial.Entry> standard = Id5Layout.select(archive);
        assertEquals(standard, Id5Layout.select(archive, false));
        List<ComponentTrial.Entry> hud = Id5Layout.select(archive, true);
        assertEquals(PATHS, standard.stream().map(Id5Layout::relative).toList());
        assertEquals(PATHS, hud.stream().map(Id5Layout::relative).toList());
        assertEquals(212_840L, standard.stream().mapToLong(entry -> entry.size).sum());
        assertEquals(184_705L, hud.stream().mapToLong(entry -> entry.size).sum());
        assertEquals(List.of(40, 0, 0, 0, 0), hud.stream().map(entry -> entry.machine).toList());
        assertEquals("nbtevo-carplay-advanced/plugin/libCarPlayMenu-hud.so", hud.get(0).name);
        assertEquals("nbtevo-carplay-advanced/plugin/CarPlayMenu-hud.xml", hud.get(1).name);
        assertEquals(standard.subList(2, 5), hud.subList(2, 5));

        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        try (ZipFile zip = new ZipFile(archive)) {
            for (ComponentTrial.Entry entry : hud) {
                try (var input = zip.getInputStream(zip.getEntry(entry.name))) {
                    byte[] content = input.readAllBytes();
                    assertEquals(entry.name, entry.size, content.length);
                    assertEquals(entry.name, entry.sha256, HexFormat.of().formatHex(sha256.digest(content)));
                }
            }
        }
    }

    @Test
    public void refusesId6ReferenceArchive() {
        assertRejected(localArchive("NBT_ID6_ZIP"));
    }

    @Test
    public void refusesClassicReferenceArchive() {
        assertRejected(localArchive("NBT_CLASSIC_ZIP"));
    }

    @Test
    public void refusesEntriesOutsideTheExactMenuLayout() {
        for (String name : List.of("/libCarPlayMenu.so", "CarPlayMenu.xml",
                "nbtevo-carplay-advanced/plugin/../CarPlayMenu.xml",
                "nbtevo-carplay-advanced/plugin/librghook.so",
                "nbtevo-carplay-advanced/plugin/boot.sh")) {
            ComponentTrial.Entry entry = new ComponentTrial.Entry(name, 1, null, 0);
            assertThrows(name, IllegalArgumentException.class, () -> Id5Layout.relative(entry));
        }
    }

    private static void assertRejected(File archive) {
        assertThrows(IOException.class, () -> Id5Layout.select(archive));
        assertThrows(IOException.class, () -> Id5Layout.select(archive, true));
    }

    private static File localArchive(String variable) {
        String path = System.getenv(variable);
        assumeTrue(variable + " must point to the reference archive", path != null && !path.isBlank());
        return new File(path);
    }
}
