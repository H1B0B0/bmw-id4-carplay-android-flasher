// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.modules.ComponentTrial

/** Maps the audited Cars Done plan to ordered entries for a private copy trial. */
internal object Id4Content {
    private const val ROOT = "NBT-Evo-ID4-1.7.2-beta-manual"
    private val digest = Regex("[a-f0-9]{64}")
    private val ordered = listOf(
        "NbtAad4/nbt-aad-id4",
        "NbtAad4/nbt-carplay",
        "NbtAad4/aa.sh",
        "NbtAad4/libNbtAad4.so",
        "NbtCarPlay4/libNbtCarPlay4.so",
        "NbtAad4/NbtAad4.xml",
        "NbtCarPlay4/NbtCarPlay4.xml",
        "NbtAad4/NbtAad4_ALL_Texts.zip",
        "NbtCarPlay4/NbtCarPlay4_ALL_Texts.zip",
        "NbtAad4/NbtAad4_ALL_Images.zip",
        "NbtCarPlay4/NbtCarPlay4_ALL_Images.zip",
        "NbtAad4/.installed-by-nbt-aad",
        "NbtCarPlay4/.installed-by-nbt-aad",
        "NbtAad4/VERSION",
        "NbtAad4/NbtAad4.manifest",
        "NbtCarPlay4/NbtCarPlay4.manifest"
    )
    private val androidAuto = ordered.filter {
        it.startsWith("NbtAad4/") && it != "NbtAad4/nbt-carplay"
    }
    private val optionalWifi = setOf("NbtAad4/nbt-wifi", "NbtAad4/wifi/wifi-firmware.pack")
    private val arm = setOf(
        "NbtAad4/nbt-aad-id4",
        "NbtAad4/nbt-carplay",
        "NbtAad4/libNbtAad4.so",
        "NbtCarPlay4/libNbtCarPlay4.so"
    )

    fun select(report: ModuleAudit.Report, carPlay: Boolean): List<ComponentTrial.Entry> {
        require(report.sha == Catalog.AACP.digest && report.files == 26) { "Unexpected ID4 archive" }
        val audited = report.entries.associateBy { it.path }
        require(audited.size == report.entries.size && audited.keys == ordered.toSet() + optionalWifi) {
            "Unexpected ID4 inventory"
        }
        require(report.entries.all { it.size in 1..32_000_000L && digest.matches(it.sha) } &&
            report.pluginBytes == report.entries.sumOf { it.size }) { "Invalid ID4 inventory metadata" }
        val paths = if (carPlay) ordered else androidAuto
        val selected = report.plan(carPlay).associateBy { it.path }
        require(selected.keys == paths.toSet()) { "Unexpected ID4 selection" }
        return paths.map { path ->
            val entry = selected.getValue(path)
            ComponentTrial.Entry("$ROOT/$path", entry.size, entry.sha, if (path in arm) 40 else 0)
        }
    }
}
