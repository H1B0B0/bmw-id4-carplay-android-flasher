// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.EnetIdentity.Family
import org.id4.studio.Evidence.Reason
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileReportTest {
    private fun report(unit: Family, why: Reason, tag: String? = null) = Evidence().apply {
        family = unit
        reason = why
        version = tag
        ethernet = true
        route = why != Reason.NO_IPV4
    }.json("0.1.0-beta.4-lab", 36, true)

    private fun parse(json: String) = ProfileReport.read(json.byteInputStream())

    @Test fun v2ObservationsNeverChooseAnEvoInterface() {
        val missing = parse(report(Family.UNKNOWN, Reason.NO_IPV4))
        assertEquals(HeadProfile.UNKNOWN, UnitProfiles.resolve(missing.family, missing.firmware, HmiHint.ID4))
        val classic = parse(report(Family.CLASSIC, Reason.CLASSIC))
        assertEquals(HeadProfile.NBT_CLASSIC, UnitProfiles.resolve(classic.family, classic.firmware))
        val evo = parse(report(Family.EVO, Reason.EVO_UNCONFIRMED, "NBTevo_Z67890A"))
        assertEquals(HeadProfile.EVO_UNRESOLVED, UnitProfiles.resolve(evo.family, evo.firmware))
    }

    @Test fun rejectsAmbiguousOrUntrustedInput() {
        val good = report(Family.CLASSIC, Reason.CLASSIC)
        val invalid = listOf(
            JSONObject(good).put("schema", "id4-compatibility/1").toString(),
            good.replaceFirst("{", "{\"installAllowed\":false,"),
            JSONObject(good).put("installAllowed", true).toString(),
            JSONObject(good).put("installAllowed", "false").toString(),
            JSONObject(good).put("firmware", "NBTevo_Z67890A").toString(),
            JSONObject(good).put("reason", "NO_IPV4").toString(),
            JSONObject(good).put("route", false).toString(),
            JSONObject(good).put("ethernet", false).toString(),
            JSONObject(good).put("authenticated", true).toString(),
            JSONObject(good).put("id4PathsObserved", true).toString(),
            JSONObject(good).put("extra", "ignored").toString(),
            JSONObject(good).put("summary", JSONObject()).toString(),
            JSONObject(good).apply { remove("ethernet") }.toString(),
            good + "  {}", good + " ".repeat(16384), "{}"
        )
        for ((i, bad) in invalid.withIndex()) assertThrows("Invalid case $i", Exception::class.java) { parse(bad) }
    }
}
