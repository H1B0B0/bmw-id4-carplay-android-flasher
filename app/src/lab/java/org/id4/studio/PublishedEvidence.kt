// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

/** Successful owner reports for exact software tags, grouped by the feature reported. */
internal object PublishedEvidence {
    data class Match(
        val androidAuto: Boolean,
        val carPlay: Boolean,
        val source: String,
        val detail: Int? = null
    )

    private const val CLASSIC_SOURCE = "https://github.com/valinet/nbt-aacp/blob/" +
        "8335a3a701dc3208a65b350b2723714e38d8bf9a/docs/COMPATIBILITY.md#all-reports-by-car"
    private const val EVO_ID4_SOURCE = "https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/" +
        "6bd263e0c9ea4a02de4010b08c1ca7ca34ef78d6/README.md#reports"

    // Include only successful feature-specific reports. A tag can also have unsuccessful reports.
    private val classicAndroidAuto = setOf(
        "NBT_B13322A", "NBT_G14024I", "NBT_H14174A", "NBT_H14202A", "NBT_I14275A",
        "NBT_I14375A", "NBT_I14472A", "NBT_K15072A", "NBT_L14275A", "NBT_L15184A",
        "NBT_L15325B", "NBT_M15392A", "NBT_M16044A", "NBT_O16255A"
    )
    private val classicCarPlay = setOf(
        "NBT_B13185A", "NBT_B13222A", "NBT_B13322A", "NBT_G14024I", "NBT_H14163B",
        "NBT_H14174A", "NBT_H14202A", "NBT_I14275A", "NBT_I14375A", "NBT_L14275A",
        "NBT_L15181A", "NBT_L15184A", "NBT_L15325B", "NBT_M15392A", "NBT_M16044A",
        "NBT_N16094A", "NBT_O16255A"
    )
    private val evoId4AndroidAuto = setOf(
        "NBTevo_D15252I", "NBTevo_E15413A", "NBTevo_E16202A", "NBTevo_E16382A"
    )
    private val evoId4CarPlay = setOf(
        "NBTevo_D15182I", "NBTevo_D15252I", "NBTevo_E15413A", "NBTevo_E15501A",
        "NBTevo_E16202A", "NBTevo_E16382A", "NBTevo_E17235A"
    )

    fun lookup(profile: HeadProfile, firmware: String?): Match? {
        val tag = firmware?.trim(' ') ?: return null
        val observation = when (profile) {
            HeadProfile.NBT_CLASSIC -> Match(
                tag in classicAndroidAuto, tag in classicCarPlay, CLASSIC_SOURCE,
                R.string.reported_modes_classic_l15325b.takeIf { tag == "NBT_L15325B" }
            )
            HeadProfile.EVO_ID4 -> Match(
                tag in evoId4AndroidAuto, tag in evoId4CarPlay, EVO_ID4_SOURCE,
                R.string.reported_modes_evo_e15413a.takeIf { tag == "NBTevo_E15413A" }
            )
            else -> return null
        }
        return observation.takeIf { it.androidAuto || it.carPlay }
    }
}
