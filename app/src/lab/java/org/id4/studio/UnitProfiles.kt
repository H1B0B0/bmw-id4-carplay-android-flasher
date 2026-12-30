package org.id4.studio

import org.id4.studio.EnetIdentity.Family

internal enum class HeadProfile {
    NBT_CLASSIC, EVO_ID4, EVO_ID5, EVO_ID6, EVO_UNRESOLVED, UNKNOWN, CONFLICT, INVALID
}

internal enum class HmiHint { UNKNOWN, ID4, ID5, ID6 }

/** Local classification of supplied observations. A software tag identifies only a family. */
internal object UnitProfiles {
    private val classicFirmware = Regex("NBT_[A-Z][0-9]{5}[A-Z]")
    private val evoFirmware = Regex("NBTevo_[A-Z][0-9]{5}[A-Z]")

    fun resolve(
        family: Family = Family.UNKNOWN,
        firmware: String? = null,
        hmi: HmiHint = HmiHint.UNKNOWN
    ): HeadProfile {
        val tag = firmware?.trim(' ').orEmpty()
        val softwareFamily = when {
            tag.isEmpty() -> Family.UNKNOWN
            classicFirmware.matches(tag) -> Family.CLASSIC
            evoFirmware.matches(tag) -> Family.EVO
            else -> return HeadProfile.INVALID
        }
        if (family != Family.UNKNOWN && softwareFamily != Family.UNKNOWN && family != softwareFamily) {
            return HeadProfile.CONFLICT
        }

        val observedFamily = if (family == Family.UNKNOWN) softwareFamily else family
        return when (observedFamily) {
            Family.UNKNOWN -> HeadProfile.UNKNOWN
            Family.CLASSIC -> when (hmi) {
                HmiHint.UNKNOWN, HmiHint.ID4 -> HeadProfile.NBT_CLASSIC
                HmiHint.ID5, HmiHint.ID6 -> HeadProfile.CONFLICT
            }
            Family.EVO -> when (hmi) {
                HmiHint.UNKNOWN -> HeadProfile.EVO_UNRESOLVED
                HmiHint.ID4 -> HeadProfile.EVO_ID4
                HmiHint.ID5 -> HeadProfile.EVO_ID5
                HmiHint.ID6 -> HeadProfile.EVO_ID6
            }
        }
    }
}
