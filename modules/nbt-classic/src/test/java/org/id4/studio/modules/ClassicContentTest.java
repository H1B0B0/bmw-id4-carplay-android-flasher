// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.id4.studio.modules.ComponentTrial.Entry;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class ClassicContentTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void selectsOnlyPinnedProjectionComponents() throws Exception {
        String path = System.getenv("NBT_CLASSIC_ZIP");
        assumeTrue(path != null && !path.isBlank());
        File archive = new File(path);
        List<Entry> entries = ClassicContent.select(archive);
        List<String> expected = List.of(
                "slot/libNbtAndroidAutoMain.so", "slot/nbt_carplay", "slot/nbt_decoder",
                "plugin/libNbtAndroidAuto.so", "slot/NbtAndroidAuto.xml",
                "slot/NbtAndroidAuto_ALL_Images.zip", "slot/NbtAndroidAuto_ALL_Texts.zip",
                "plugin/NbtAndroidAuto.manifest");
        String prefix = "NBT-AndroidAuto-Installer-2026.12.25.154-0d6c4616-python/payload/";
        assertEquals(expected.stream().map(name -> prefix + name).toList(),
                entries.stream().map(entry -> entry.name).toList());
        assertEquals(8_570_832L, entries.stream().mapToLong(entry -> entry.size).sum());

        try (ZipFile zip = new ZipFile(archive)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Entry entry : entries) {
                ZipEntry member = zip.getEntry(entry.name);
                assertEquals(entry.size, member.getSize());
                try (InputStream stream = new DigestInputStream(zip.getInputStream(member), digest)) {
                    verifyMachine(entry, stream.readNBytes(20));
                    long bytes = stream.transferTo(OutputStream.nullOutputStream());
                    assertEquals(entry.size - 20, bytes);
                }
                assertEquals(entry.sha256, HexFormat.of().formatHex(digest.digest()));
            }
        }
    }

    @Test
    public void rejectsUnpinnedArchiveEvenWhenItContainsAnAllowedMember() throws IOException {
        File archive = temp.newFile("unverified.zip");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry(
                    "NBT-AndroidAuto-Installer-2026.12.25.154-0d6c4616-python/payload/slot/nbt_carplay"));
            zip.write(new byte[] {1, 2, 3});
            zip.closeEntry();
        }
        assertThrows(IOException.class, () -> ClassicContent.select(archive));
    }

    private static void verifyMachine(Entry entry, byte[] header) {
        assertEquals(20, header.length);
        boolean elf = header[0] == 0x7f && header[1] == 'E' && header[2] == 'L' && header[3] == 'F';
        int machine = 0;
        if (elf) {
            assertEquals(1, header[4]); // ELF32.
            assertEquals(1, header[5]); // Little-endian.
            machine = Byte.toUnsignedInt(header[18]) | (Byte.toUnsignedInt(header[19]) << 8);
            assertEquals(3, machine);
        }
        assertEquals(entry.machine, machine);
    }
}
