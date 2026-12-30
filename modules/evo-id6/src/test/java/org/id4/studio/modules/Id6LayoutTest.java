// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class Id6LayoutTest {
    private static final String DIRECTORY = "Plugins/NbtAad/";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void selectsThePinnedApplicationAndAllResourcesTogether() throws IOException {
        String path = System.getenv("NBT_ID6_ZIP");
        assumeTrue("NBT_ID6_ZIP must point to the reference archive", path != null && !path.isBlank());
        File archive = new File(path);
        List<ComponentTrial.Entry> components = Id6Layout.select(archive);
        assertEquals(List.of(
                DIRECTORY + "libNbtAad.so",
                DIRECTORY + "NbtAad.xml",
                DIRECTORY + "NbtAad_ALL_Images.zip",
                DIRECTORY + "NbtAad_ALL_Texts.zip",
                DIRECTORY + "NbtAad.manifest"),
                components.stream().map(Id6Layout::relative).toList());

        ComponentTrial.Report report = ComponentTrial.run(
                folder.getRoot(), archive, new EvoId6Module().archive(), components);
        assertEquals(5, report.files);
        assertEquals(314_415L, report.bytes);
        assertEquals(1, report.nativeFiles);
        assertEquals(40, report.machine);
    }

    @Test
    public void rejectsWrongProfileAndOversizedArchives() throws IOException {
        File foreign = folder.newFile("id4.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(foreign.toPath()))) {
            zip.putNextEntry(new ZipEntry("NbtAad4/NbtAad4.manifest"));
            zip.write(1);
        }
        assertThrows(IOException.class, () -> Id6Layout.select(foreign));

        File oversized = folder.newFile("oversized.zip");
        Files.write(oversized.toPath(), new byte[171_475]);
        assertThrows(IOException.class, () -> Id6Layout.select(oversized));
    }

    @Test
    public void rejectsPathsAndMetadataOutsideThePinnedPlan() {
        ComponentTrial.Entry library = Id6Content.COMPONENTS.get(0);
        for (String name : List.of(
                "Releases/../libNbtAad.so",
                "Releases/LibNbtAad.so",
                "Releases\\libNbtAad.so",
                "Releases/libNbtAad.so/",
                "Releases/nbt-aad",
                "/Releases/libNbtAad.so")) {
            assertThrows(IllegalArgumentException.class, () -> Id6Layout.relative(new ComponentTrial.Entry(
                    name, library.size, library.sha256, library.machine)));
        }
        assertThrows(IllegalArgumentException.class, () -> Id6Layout.relative(new ComponentTrial.Entry(
                library.name, library.size, library.sha256, 3)));
        assertThrows(IllegalArgumentException.class, () -> Id6Layout.relative(new ComponentTrial.Entry(
                library.name, library.size + 1, library.sha256, library.machine)));
        assertThrows(IllegalArgumentException.class, () -> Id6Layout.relative(new ComponentTrial.Entry(
                library.name, library.size, "0".repeat(64), library.machine)));
        assertThrows(IllegalArgumentException.class, () -> Id6Layout.relative(null));
    }
}
