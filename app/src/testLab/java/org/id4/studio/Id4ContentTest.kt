// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Id4ContentTest {
    private fun embeddedReport() = ModuleAudit(RuntimeEnvironment.getApplication()).embedded()

    @Test fun androidAutoAndCombinedPlansMatchTheEmbeddedAudit() {
        val report = embeddedReport()
        val root = "NBT-Evo-ID4-1.7.2-beta-manual/"
        val androidAuto = Id4Content.select(report, carPlay = false)
        val combined = Id4Content.select(report, carPlay = true)

        assertEquals(9, androidAuto.size)
        assertEquals(1_392_804L, androidAuto.sumOf { it.size })
        assertEquals(16, combined.size)
        assertEquals(3_186_336L, combined.sumOf { it.size })
        assertEquals(root + "NbtAad4/NbtAad4.manifest", androidAuto.last().name)
        assertEquals(listOf(root + "NbtAad4/NbtAad4.manifest", root + "NbtCarPlay4/NbtCarPlay4.manifest"),
            combined.takeLast(2).map { it.name })
        assertEquals(root + "NbtAad4/nbt-aad-id4", combined.first().name)
        assertEquals(root + "NbtAad4/nbt-carplay", combined[1].name)

        assertFalse(androidAuto.any { it.name.contains("NbtCarPlay4/") || it.name.endsWith("/nbt-carplay") })
        assertFalse(combined.any { it.name.contains("wifi", ignoreCase = true) })
        assertEquals(
            setOf(root + "NbtAad4/nbt-aad-id4", root + "NbtAad4/nbt-carplay",
                root + "NbtAad4/libNbtAad4.so", root + "NbtCarPlay4/libNbtCarPlay4.so"),
            combined.filter { it.machine == 40 }.map { it.name }.toSet()
        )
        assertEquals(12, combined.count { it.machine == 0 })

        for ((withCarPlay, plan) in listOf(false to androidAuto, true to combined)) {
            assertEquals(
                report.plan(withCarPlay).associate { root + it.path to (it.size to it.sha) },
                plan.associate { it.name to (it.size to it.sha256) }
            )
        }
        val reversed = Id4Content.select(report.copy(entries = report.entries.reversed()), carPlay = true)
        assertEquals(combined.map { it.name }, reversed.map { it.name })
    }

    @Test fun rejectsContradictoryAuditsForEitherMode() {
        val report = embeddedReport()
        val first = report.entries.first()
        val others = report.entries.drop(1)
        val invalid = listOf(
            report.copy(sha = "0".repeat(64)),
            report.copy(files = 25),
            report.copy(pluginBytes = report.pluginBytes + 1),
            report.copy(entries = others),
            report.copy(entries = others + others.first()),
            report.copy(entries = others + first.copy(path = "NbtAad4/unexpected")),
            report.copy(entries = others + first.copy(sha = "invalid")),
            report.copy(pluginBytes = report.pluginBytes - first.size, entries = others + first.copy(size = 0))
        )
        for (invalidReport in invalid) {
            for (withCarPlay in listOf(false, true)) {
                assertThrows(IllegalArgumentException::class.java) {
                    Id4Content.select(invalidReport, withCarPlay)
                }
            }
        }
    }
}
