package org.id4.studio

import org.id4.studio.EnetIdentity.Family
import org.id4.studio.HeadProfile.*
import org.junit.Assert.assertEquals
import org.junit.Test

class UnitProfilesTest {
    private val classicTag = "NBT_A12345Z"
    private val evoTag = "NBTevo_Z67890A"

    @Test fun resolvesEveryCombinationOfFamilyFirmwareAndHmi() {
        val unknown = List(4) { UNKNOWN }
        val classic = listOf(NBT_CLASSIC, NBT_CLASSIC, CONFLICT, CONFLICT)
        val evo = listOf(EVO_UNRESOLVED, EVO_ID4, EVO_ID5, EVO_ID6)
        val conflict = List(4) { CONFLICT }
        val cases = listOf(
            Triple(Family.UNKNOWN, null, unknown),
            Triple(Family.UNKNOWN, classicTag, classic),
            Triple(Family.UNKNOWN, evoTag, evo),
            Triple(Family.CLASSIC, null, classic),
            Triple(Family.CLASSIC, classicTag, classic),
            Triple(Family.CLASSIC, evoTag, conflict),
            Triple(Family.EVO, null, evo),
            Triple(Family.EVO, classicTag, conflict),
            Triple(Family.EVO, evoTag, evo)
        )
        val hints = listOf(HmiHint.UNKNOWN, HmiHint.ID4, HmiHint.ID5, HmiHint.ID6)
        for ((family, firmware, expected) in cases) {
            for ((hmi, profile) in hints.zip(expected)) {
                assertEquals("$family / $firmware / $hmi", profile, UnitProfiles.resolve(family, firmware, hmi))
            }
        }
        assertEquals(UNKNOWN, UnitProfiles.resolve())
    }

    @Test fun acceptsOnlyPlainSpacesAroundTagsAndUsesNoReleaseLetterAsAnHmiHint() {
        assertEquals(UNKNOWN, UnitProfiles.resolve(firmware = ""))
        assertEquals(NBT_CLASSIC, UnitProfiles.resolve(Family.CLASSIC, "   "))
        assertEquals(NBT_CLASSIC, UnitProfiles.resolve(firmware = " $classicTag "))
        for (letter in 'A'..'Z') {
            val tag = " NBTevo_${letter}12345Z "
            assertEquals(EVO_UNRESOLVED, UnitProfiles.resolve(firmware = tag))
            assertEquals(EVO_ID4, UnitProfiles.resolve(firmware = tag, hmi = HmiHint.ID4))
            assertEquals(EVO_ID5, UnitProfiles.resolve(firmware = tag, hmi = HmiHint.ID5))
            assertEquals(EVO_ID6, UnitProfiles.resolve(firmware = tag, hmi = HmiHint.ID6))
        }
    }

    @Test fun rejectsMalformedTagsEvenWhenOtherObservationsArePresent() {
        val malformed = listOf(
            "VID_TEST", "HU_NBT", "ID4", "ID5", "ID6", "NBT", "NBTEVO_Z67890A",
            "NBT_123456A", "NBT_A1234Z", "NBT_A123456Z", "NBT_A12345z", "NBT_A12345",
            "NBTevo_z67890A", "NBTevo_Z6789A", "NBTevo_Z678900A", "NBTevo_Z67890",
            "NBT_A１２３４５Z", "NBT_A12 45Z", "$classicTag.txt", "version=$evoTag",
            "$evoTag $classicTag", "$evoTag;ID5", "$evoTag\nID6", "$evoTag\r\n",
            "\t$classicTag", "$evoTag\u0000", "\t"
        )
        for (tag in malformed) {
            for (family in Family.values()) {
                for (hmi in HmiHint.entries) {
                    assertEquals("${tag.escapeForMessage()} / $family / $hmi", INVALID,
                        UnitProfiles.resolve(family, tag, hmi))
                }
            }
        }
    }

    private fun String.escapeForMessage() = replace("\n", "\\n").replace("\r", "\\r")
        .replace("\t", "\\t").replace("\u0000", "\\0")
}
