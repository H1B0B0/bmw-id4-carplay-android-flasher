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
        ethernet = why != Reason.NO_ADAPTER
        route = when (why) {
            Reason.NO_ADAPTER, Reason.NO_IPV4, Reason.IPV4_WRONG_RANGE, Reason.IPV4_WRONG_PREFIX -> false
            else -> true
        }
    }.json("0.1.0-beta.4-lab", 36, true)

    private fun parse(json: String) = ProfileReport.read(json.byteInputStream())

    @Test fun annotatedClassicRoundTripKeepsOnlyValidatedCableFields() {
        val report = JSONObject(report(Family.CLASSIC, Reason.CLASSIC))
            .put("summary", "Sensitive import text")
            .put("networkTransport", "TETHER_CANDIDATE").put("interfaceClass", "ETH")
            .put("ipv4Range", "PRIVATE_10").put("ipv4Prefix", 24).put("networkDetail", "READY")
        val declared = requireNotNull(parse(report.toString()).withReference(" nbt_l15325b "))
        val json = declared.annotatedJson("0.1.0-beta.13-lab", 34, true)
        assertEquals(declared, parse(json))
        assertEquals("NBT_L15325B", declared.screenReference)
        assertNull(declared.firmware)
        assertFalse(json.contains("Sensitive import text"))
        assertEquals("UNAUTHENTICATED_ENET", JSONObject(json).getString("evidence"))
        assertEquals("READY", JSONObject(json).getString("networkDetail"))
        assertFalse(JSONObject(json).getBoolean("installAllowed"))
        for (invalid in listOf("nbt_l15325b", "NBTevo_E15413A", "NBT_1234567", "NBT_A12345Z extra",
            "NBT_A12345Z\n", "NBT_A12345\u017f", "WBA00000000000000", "", JSONObject.NULL, true)) {
            val bad = JSONObject(json).put("screenReference", invalid)
            assertThrows(Exception::class.java) { parse(bad.toString()) }
        }
        assertThrows(Exception::class.java) { parse(json.replaceFirst("{", "{\"screenReference\":\"NBT_B11111C\",")) }
    }

    @Test fun offlineDeclarationCannotInventADiagnosticOrReplaceObservedFirmware() {
        val entered = requireNotNull(ProfileReport(Family.UNKNOWN, null, null).withReference("nbtevo_e15413a"))
        val raw = entered.annotatedJson("0.1.0-beta.13-lab", 34, false)
        assertEquals(entered.copy(origin = ProfileReport.Origin("0.1.0-beta.13-lab", 34)), parse(raw))
        assertNull(parse(raw).reason)
        assertEquals("NBTevo_E15413A", parse(raw).screenReference)
        for ((key, value) in listOf("type" to "EVO", "firmware" to "NBTevo_E15413A", "route" to true,
            "ethernet" to true, "evidence" to "UNAUTHENTICATED_ENET", "installAllowed" to true,
            "activeHmi" to "ID4", "authenticated" to true, "SWFL" to "x", "screenReference" to null)) {
            assertThrows(key, Exception::class.java) { parse(JSONObject(raw).put(key, value).toString()) }
        }
        val measured = report(Family.EVO, Reason.EVO_UNCONFIRMED, "NBTevo_Z67890A")
        assertNull(parse(measured).withReference("NBTevo_E15413A"))
        assertThrows(Exception::class.java) {
            parse(JSONObject(measured).put("screenReference", "NBTevo_E15413A").toString())
        }
    }

    @Test fun manualInputNeverFixesNetworkFailure() {
        for (reason in listOf(Reason.NO_IPV4, Reason.IPV4_WRONG_RANGE, Reason.ROUTE)) {
            val original = JSONObject(report(Family.UNKNOWN, reason)).put("route", false)
            val annotated = requireNotNull(parse(original.toString()).withReference("NBT_L15325B"))
            val again = parse(annotated.annotatedJson("0.1.0-beta.13-lab", 36, true))
            assertEquals(annotated, again)
            assertEquals(Family.UNKNOWN, again.family)
            assertNull(again.firmware)
            assertEquals(false, again.route)
            assertEquals(reason, again.reason)
        }
    }

    @Test fun contradictoryRouteAndUntrustedMetadataCannotBecomeObservations() {
        val raw = JSONObject(report(Family.UNKNOWN, Reason.ROUTE))
        for (annotated in listOf(false, true)) {
            if (annotated) raw.put("screenReference", "NBT_L15325B")
            assertThrows(Exception::class.java) { parse(raw.toString()) }
        }
        raw.put("route", JSONObject.NULL).put("app", "private text").put("androidApi", 100000)
        val exported = JSONObject(parse(raw.toString()).annotatedJson("0.1.0-beta.13-lab", 34, true))
        for (key in listOf("route", "app", "androidApi")) assertTrue(exported.isNull(key))
        raw.remove("screenReference")
        raw.put("evidence", "PARTIAL_SSH")
        assertNull(parse(raw.toString()).withReference("NBT_L15325B"))
    }

    @Test fun v2ObservationsNeverChooseAnEvoInterface() {
        val missing = parse(report(Family.UNKNOWN, Reason.NO_IPV4))
        assertEquals(HeadProfile.UNKNOWN, UnitProfiles.resolve(missing.family, missing.firmware, HmiHint.ID4))
        val classic = parse(report(Family.CLASSIC, Reason.CLASSIC))
        assertEquals(HeadProfile.NBT_CLASSIC, UnitProfiles.resolve(classic.family, classic.firmware))
        val evo = parse(report(Family.EVO, Reason.EVO_UNCONFIRMED, "NBTevo_Z67890A"))
        assertEquals(HeadProfile.EVO_UNRESOLVED, UnitProfiles.resolve(evo.family, evo.firmware))
    }

    @Test fun distinguishesIpv4FailuresInV2ReportsWithoutExportingNetworkAddresses() {
        val reasons = listOf(Reason.NO_IPV4, Reason.IPV4_WRONG_RANGE, Reason.IPV4_WRONG_PREFIX)
        val previousKeys = JSONObject(report(Family.UNKNOWN, Reason.NO_IPV4)).keys().asSequence().toSet()
        for (reason in reasons) {
            val exported = JSONObject(report(Family.UNKNOWN, reason))
            assertEquals(previousKeys, exported.keys().asSequence().toSet())
            assertEquals("id4-compatibility/2", exported.getString("schema"))
            assertEquals(reason.name, exported.getString("reason"))
            assertEquals("Installation refusée · UNKNOWN · inconnu · ${reason.name}",
                exported.getString("summary"))
            assertTrue(exported.getBoolean("ethernet"))
            assertFalse(exported.getBoolean("route"))
            assertFalse(exported.getBoolean("installAllowed"))
            assertEquals(ProfileReport(Family.UNKNOWN, null, reason, ethernet = true, route = false,
                origin = ProfileReport.Origin("0.1.0-beta.4-lab", 36)), parse(exported.toString()))
        }
        assertEquals(Reason.NO_ADAPTER, parse(report(Family.UNKNOWN, Reason.NO_ADAPTER)).reason)
    }

    @Test fun rejectsNetworkAndSshClaimsForAnInvalidIpv4Configuration() {
        val invalidClaims = listOf(
            "type" to "CLASSIC",
            "evidence" to "PARTIAL_SSH",
            "ethernet" to false,
            "route" to true,
            "sshGreeting" to true,
            "hostKeyMatched" to true,
            "authenticated" to true,
            "firmware" to "NBTevo_Z67890A",
            "localIpv4" to "192.0.2.1",
            "prefixLength" to 24
        )
        for (reason in listOf(Reason.IPV4_WRONG_RANGE, Reason.IPV4_WRONG_PREFIX)) {
            val good = report(Family.UNKNOWN, reason)
            for ((field, value) in invalidClaims) {
                val bad = JSONObject(good).put(field, value).toString()
                assertThrows("$reason with $field", Exception::class.java) { parse(bad) }
            }
        }
    }

    @Test fun extendedReportKeepsOnlyExistingVehicleObservations() {
        val legacy = report(Family.UNKNOWN, Reason.IPV4_WRONG_RANGE)
        val extended = JSONObject(legacy)
            .put("networkTransport", "TETHER_CANDIDATE")
            .put("interfaceClass", "ETH")
            .put("ipv4Range", "PRIVATE_172")
            .put("ipv4Prefix", 28)
            .put("networkDetail", "DIRECT_ONLY")
        for (prefix in listOf(0, 28, 32, JSONObject.NULL)) {
            extended.put("ipv4Prefix", prefix)
            val observation = parse(extended.toString())
            assertEquals(parse(legacy), observation.copy(link = null))
            assertEquals(LinkSummary.Detail.DIRECT_ONLY, observation.link?.detail)
        }
        for (field in listOf("networkTransport", "interfaceClass", "ipv4Range", "ipv4Prefix", "networkDetail")) {
            val partial = JSONObject(extended.toString()).apply { remove(field) }
            assertThrows("Missing $field", IllegalArgumentException::class.java) { parse(partial.toString()) }
        }
        val invalid = listOf(
            "networkTransport" to "WIFI",
            "interfaceClass" to "eth0",
            "interfaceClass" to JSONObject.NULL,
            "ipv4Range" to "192.0.2.1",
            "ipv4Prefix" to "28",
            "ipv4Prefix" to false,
            "ipv4Prefix" to -1,
            "ipv4Prefix" to 33,
            "ipv4Prefix" to 24.5,
            "networkDetail" to "arbitrary device name",
            "localIpv4" to "192.0.2.1",
            "ethernet" to false,
            "route" to true,
            "installAllowed" to true,
            "authenticated" to true,
        )
        for ((key, value) in invalid) {
            val bad = JSONObject(extended.toString()).put(key, value)
            assertThrows("Invalid $key", Exception::class.java) { parse(bad.toString()) }
        }
        val prefix = extended.put("ipv4Prefix", 24).toString()
        assertThrows(Exception::class.java) { parse(prefix.replace("\"ipv4Prefix\":24", "\"ipv4Prefix\":24.0")) }
        assertThrows(IllegalArgumentException::class.java) {
            parse(prefix.replaceFirst("{", "{\"networkDetail\":\"UNKNOWN\","))
        }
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
