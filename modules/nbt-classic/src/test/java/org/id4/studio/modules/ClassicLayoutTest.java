// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.id4.studio.modules.ClassicLayout.Exclusion;
import org.id4.studio.modules.ComponentTrial.Entry;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class ClassicLayoutTest {
    private static final String PAYLOAD =
            "NBT-AndroidAuto-Installer-2026.12.25.154-0d6c4616-python/payload/";

    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void selectsThePinnedApplicationLayoutAndAccountsForEachManifestRow() throws IOException {
        String path = System.getenv("NBT_CLASSIC_ZIP");
        assumeTrue(path != null && !path.isBlank());
        ClassicLayout.Plan plan = ClassicLayout.inspect(new File(path));

        assertEquals(List.of(
                "slot/nbt_knob", "slot/nbt_hwvideo", "slot/decode_runner", "slot/nbt_cluster",
                "slot/accessory_window", "slot/libNbtAndroidAutoMain.so", "slot/NbtAndroidAuto.xml",
                "slot/NbtAndroidAuto_ALL_Texts.zip", "slot/NbtAndroidAuto_ALL_Images.zip",
                "Plugins/NbtAndroidAuto/libNbtAndroidAuto.so",
                "Plugins/NbtAndroidAuto/NbtAndroidAuto.manifest", "slot/nbt_decoder",
                "slot/nbt_notice.font", "slot/nbt_carplay", "NbtAndroidAutoRT/carplay.oem-icon.png"),
                plan.entries.stream().map(ClassicLayout::relative).toList());
        assertEquals(9_570_613L, plan.entries.stream().mapToLong(entry -> entry.size).sum());
        assertEquals(9L, plan.entries.stream().filter(entry -> entry.machine == 3).count());
        assertEquals(6L, plan.entries.stream().filter(entry -> entry.machine == 0).count());
        assertEquals(Map.of(Exclusion.IDENTITY, 5, Exclusion.ACCESS_TOOL, 6,
                Exclusion.SYSTEM_INTEGRATION, 7, Exclusion.SCRIPT, 5, Exclusion.FIRMWARE, 4,
                Exclusion.NETWORK_INTEGRATION, 4, Exclusion.UNREVIEWED, 0), plan.exclusions);
        assertEquals(46, plan.entries.size()
                + plan.exclusions.values().stream().mapToInt(Integer::intValue).sum());

        Entry decoder = plan.entries.stream()
                .filter(entry -> entry.name.equals(PAYLOAD + "slot/nbt_decoder"))
                .findFirst().orElseThrow();
        assertEquals(2_977_083, decoder.size);
        assertEquals("2457ee188ce2e202c2310c61f99922c4a8e066585d3279d4f953a81f89779153", decoder.sha256);
    }

    @Test
    public void refusesAnArchiveForAnotherProfile() throws IOException {
        File archive = temp.newFile("other-profile.zip");
        Files.write(archive.toPath(), new byte[] {1, 2, 3});
        assertThrows(IOException.class, () -> ClassicLayout.select(archive));
    }

    @Test
    public void acceptsOnlyPinnedApplicationNamesAsVolumePaths() {
        assertEquals("slot/nbt_decoder", ClassicLayout.relative(entry(PAYLOAD + "slot/nbt_decoder")));
        assertThrows(IllegalArgumentException.class, () -> ClassicLayout.relative(null));
        assertThrows(IllegalArgumentException.class, () -> ClassicLayout.relative(entry("/slot/nbt_decoder")));
        assertThrows(IllegalArgumentException.class, () -> ClassicLayout.relative(entry(PAYLOAD + "slot/../slot/nbt_decoder")));
        assertThrows(IllegalArgumentException.class, () -> ClassicLayout.relative(entry(PAYLOAD + "srm/srm.cfg")));
        assertThrows(IllegalArgumentException.class, () -> ClassicLayout.relative(entry(PAYLOAD + "slot/restart.sh")));
    }

    private static Entry entry(String name) {
        return new Entry(name, 1, "0".repeat(64), 0);
    }
}
