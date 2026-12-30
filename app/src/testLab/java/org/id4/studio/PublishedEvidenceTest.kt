// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.HeadProfile.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PublishedEvidenceTest {
    @Test fun classicEvidenceRequiresSuccessfulReportsForEachFeature() {
        val source = "https://github.com/valinet/nbt-aacp/blob/" +
            "8335a3a701dc3208a65b350b2723714e38d8bf9a/docs/COMPATIBILITY.md#all-reports-by-car"
        assertEquals(PublishedEvidence.Match(true, true, source, R.string.reported_modes_classic_l15325b),
            PublishedEvidence.lookup(NBT_CLASSIC, " NBT_L15325B "))
        assertEquals(PublishedEvidence.Match(true, false, source),
            PublishedEvidence.lookup(NBT_CLASSIC, "NBT_I14472A"))
        assertEquals(PublishedEvidence.Match(false, true, source),
            PublishedEvidence.lookup(NBT_CLASSIC, "NBT_N16094A"))
        assertNull(PublishedEvidence.lookup(NBT_CLASSIC, "NBT_C12341I"))
        assertNull(PublishedEvidence.lookup(NBT_CLASSIC, "NBT_L14472A"))
    }

    @Test fun evoEvidenceUsesExactId4OwnerReports() {
        val source = "https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/" +
            "6bd263e0c9ea4a02de4010b08c1ca7ca34ef78d6/README.md#reports"
        assertEquals(PublishedEvidence.Match(true, true, source, R.string.reported_modes_evo_e15413a),
            PublishedEvidence.lookup(EVO_ID4, "NBTevo_E15413A"))
        assertEquals(PublishedEvidence.Match(false, true, source),
            PublishedEvidence.lookup(EVO_ID4, "NBTevo_D15182I"))
        assertEquals(PublishedEvidence.Match(true, true, source),
            PublishedEvidence.lookup(EVO_ID4, "NBTevo_D15252I"))
        assertEquals(PublishedEvidence.Match(false, true, source),
            PublishedEvidence.lookup(EVO_ID4, "NBTevo_E15501A"))
        assertEquals(PublishedEvidence.Match(true, true, source),
            PublishedEvidence.lookup(EVO_ID4, "NBTevo_E16202A"))
        assertEquals(PublishedEvidence.Match(true, true, source),
            PublishedEvidence.lookup(EVO_ID4, "NBTevo_E16382A"))
        assertEquals(PublishedEvidence.Match(false, true, source),
            PublishedEvidence.lookup(EVO_ID4, "NBTevo_E17235A"))
        assertNull(PublishedEvidence.lookup(EVO_ID4, "NBTevo_E15351B"))
    }

    @Test fun refusesOtherProfilesAndTagsWithDifferentSpelling() {
        for (profile in HeadProfile.entries - setOf(NBT_CLASSIC, EVO_ID4)) {
            assertNull(PublishedEvidence.lookup(profile, "NBTevo_E15413A"))
        }
        for (tag in listOf(null, "NBT_L15325", "NBT_L15325A", "nbt_l15325b",
            "NBT_L15325B\n", "NBTevo_E15413A", "Version NBT_L15325B")) {
            assertNull(PublishedEvidence.lookup(NBT_CLASSIC, tag))
        }
        assertNull(PublishedEvidence.lookup(EVO_ID4, "NBT_L15325B"))
    }
}
