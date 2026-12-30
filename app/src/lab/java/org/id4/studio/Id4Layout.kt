// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.modules.ComponentTrial

/** Source entries for a private copy beneath the local HMI writable root. */
internal object Id4Layout {
    private const val ARCHIVE_ROOT = "NBT-Evo-ID4-1.7.2-beta-manual/"
    private const val PLUGINS = "Plugins/"

    // Cars Done 1.7.2-beta, installer/headunit.py FILES without the USB Wi-Fi pair.
    // Keep both manifests after the files they reference, Android Auto first.
    private val sourcePaths = listOf(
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
        "NbtAad4/NbtAad4.manifest",
        "NbtCarPlay4/NbtCarPlay4.manifest"
    )
    private val destinations = sourcePaths.associate { path -> ARCHIVE_ROOT + path to PLUGINS + path }

    /** Metadata written by the upstream installer. The copy plan does not create it. */
    val installerMetadata: List<String> = listOf(
        PLUGINS + "NbtAad4/.installed-by-nbt-aad",
        PLUGINS + "NbtCarPlay4/.installed-by-nbt-aad",
        PLUGINS + "NbtAad4/VERSION"
    )

    fun select(report: ModuleAudit.Report): List<ComponentTrial.Entry> {
        val audited = Id4Content.select(report, carPlay = true).associateBy { it.name }
        return destinations.keys.map { name -> audited.getValue(name) }
    }

    fun relative(entry: ComponentTrial.Entry): String =
        requireNotNull(destinations[entry.name]) { "Unexpected ID4 copy entry" }
}
