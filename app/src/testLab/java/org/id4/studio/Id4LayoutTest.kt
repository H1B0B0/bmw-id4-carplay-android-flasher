// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.modules.ComponentTrial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Id4LayoutTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val archiveRoot = "NBT-Evo-ID4-1.7.2-beta-manual/"
    private val plugins = listOf("NbtAad4", "NbtCarPlay4")

    @Test fun followsUpstreamCopyOrderWithDistinctSourceAndLocalPaths() {
        val report = ModuleAudit(app).embedded()
        val selected = Id4Layout.select(report)
        val pcPaths = listOf("NbtAad4/nbt-aad-id4", "NbtAad4/nbt-carplay", "NbtAad4/aa.sh") +
            listOf("lib%s.so", "%s.xml", "%s_ALL_Texts.zip", "%s_ALL_Images.zip", "%s.manifest")
                .flatMap { format -> plugins.map { "$it/" + format.replace("%s", it) } }
        val metadata = listOf("NbtAad4/.installed-by-nbt-aad", "NbtCarPlay4/.installed-by-nbt-aad", "NbtAad4/VERSION")

        assertEquals(13, selected.size)
        assertEquals(3_186_309L, selected.sumOf { it.size })
        assertEquals(4, selected.count { it.machine == 40 })
        assertEquals(pcPaths.map { archiveRoot + it }, selected.map { it.name })
        assertEquals(pcPaths.map { "Plugins/$it" }, selected.map(Id4Layout::relative))
        assertEquals(metadata.map { "Plugins/$it" }, Id4Layout.installerMetadata)
        assertEquals((pcPaths + metadata).toSet(), report.plan(carPlay = true).map { it.path }.toSet())
        assertEquals(
            Id4Layout.select(report.copy(entries = report.entries.reversed())).map { it.name },
            selected.map { it.name }
        )

        val audited = report.entries.associateBy { archiveRoot + it.path }
        for (entry in selected) {
            val source = audited.getValue(entry.name)
            assertEquals(source.size, entry.size)
            assertEquals(source.sha, entry.sha256)
        }
    }

    @Test fun bothManifestsFollowTheirLibraryAndResources() {
        val selected = Id4Layout.select(ModuleAudit(app).embedded())
        val manifestPaths = plugins.map { "$it/$it.manifest" }
        assertEquals(manifestPaths.map { archiveRoot + it }, selected.takeLast(2).map { it.name })
        val contents = manifestContents(manifestPaths.map { archiveRoot + it }.toSet())
        val payload = selected.dropLast(2).map(Id4Layout::relative).toSet()
        for ((plugin, manifest) in plugins.zip(selected.takeLast(2))) {
            val xml = contents.getValue(manifest.name)
            assertTrue(xml.contains("<name>$plugin</name>"))
            for (file in listOf("lib$plugin.so", "$plugin.xml", "${plugin}_ALL_Texts.zip", "${plugin}_ALL_Images.zip")) {
                assertTrue(xml.contains("{pluginDir}/$file"))
                assertTrue("Plugins/$plugin/$file" in payload)
            }
        }
    }

    @Test fun refusesInconsistentInventories() {
        val report = ModuleAudit(app).embedded()
        val first = report.entries.first()
        val invalid = listOf(
            report.copy(files = 25),
            report.copy(sha = "0".repeat(64)),
            report.copy(pluginBytes = report.pluginBytes - 1),
            report.copy(entries = report.entries.drop(1) + report.entries.last()),
            report.copy(entries = report.entries.drop(1) + first.copy(path = "NbtAad4/../VERSION")),
            report.copy(entries = report.entries.drop(1) + first.copy(sha = "invalid"))
        )
        for (candidate in invalid) {
            assertThrows(IllegalArgumentException::class.java) { Id4Layout.select(candidate) }
        }
    }

    @Test fun refusesAnythingOutsideTheCopyAllowlist() {
        val invalid = listOf(
            "NbtAad4/aa.sh",
            "/" + archiveRoot + "NbtAad4/aa.sh",
            archiveRoot + "NbtAad4\\aa.sh",
            archiveRoot + "NbtAad4/../NbtAad4/aa.sh",
            archiveRoot + "NbtAad4//aa.sh",
            archiveRoot + "nbtaad4/aa.sh",
            archiveRoot + "aa.sh",
            archiveRoot + "menu.sh",
            archiveRoot + "NbtAad4/nbt-wifi",
            archiveRoot + "NbtAad4/wifi/wifi-firmware.pack",
            archiveRoot + "NbtAad4/VERSION",
            archiveRoot + "NbtAad4/.installed-by-nbt-aad",
            archiveRoot + "NbtCarPlay4/.installed-by-nbt-aad"
        )
        for (path in invalid) {
            val entry = ComponentTrial.Entry(path, 1, "0".repeat(64), 0)
            assertThrows(IllegalArgumentException::class.java) { Id4Layout.relative(entry) }
        }
    }

    private fun manifestContents(names: Set<String>): Map<String, String> {
        val contents = mutableMapOf<String, String>()
        ZipInputStream(app.assets.open(Catalog.AACP.filename)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name in names) contents[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
            }
        }
        return contents
    }
}
