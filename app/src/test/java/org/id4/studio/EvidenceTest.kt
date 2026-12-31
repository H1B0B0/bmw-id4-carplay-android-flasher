package org.id4.studio

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EvidenceTest {
    @Test fun redaction() {
        val e = Evidence()
        assertThrows(IllegalArgumentException::class.java) { e.json("0.1.0",34,true) }
        val secret = "WBA12345678912345 169.254.199.99 AA:BB:CC:DD:EE:FF secret@example.org SHA256:example"
        e.reason = Evidence.Reason.SSH_INCOMPLETE
        e.record(Probe.Query.OS, "QNX hidden 6.6.0 $secret armle")
        e.record(Probe.Query.SPACE, "$secret /fs/sda1")
        e.record(Probe.Query.VERSION, "NBTevo_E15413A NBT_extra $secret")
        val raw = e.json(secret,34,true)
        for (token in secret.split(" ") + "hidden") assertFalse(raw.contains(token))
        val json = JSONObject(raw)
        for (field in listOf("app","freeKiB","firmware","HWEL","BTLD","authenticated"))
            assertTrue(json.isNull(field))
        assertEquals("6.6.0",json.getString("qnx"))
        assertFalse(json.getBoolean("installAllowed"))
    }

    @Test fun noGo() {
        val e = Evidence()
        e.family = EnetIdentity.Family.EVO
        e.reason = Evidence.Reason.EVO_UNCONFIRMED
        assertEquals("UNAUTHENTICATED_ENET", JSONObject(e.json("0.1.0",34,false)).getString("evidence"))
        e.authenticated = true
        e.key = true
        e.record(Probe.Query.ROOT,"0")
        e.record(Probe.Query.OS,"QNX node 6.5.0 armle")
        listOf(Probe.Query.EVO,Probe.Query.ID4,Probe.Query.USER_DATA).forEach { e.record(it,"") }
        e.record(Probe.Query.VERSION,Probe.CANDIDATE)
        e.reason = Evidence.Reason.HARDWARE_UNPROVEN
        val json = JSONObject(e.json("0.1.0-beta.1",34,false))
        assertEquals("EVO",json.getString("type"))
        assertTrue(json.getBoolean("id4PathsObserved"))
        for (key in listOf("activeHmi","hmiVersion","HWEL","ramMiB")) assertTrue(json.isNull(key))
        assertEquals(Probe.CANDIDATE,json.getString("firmware"))
        assertFalse(json.getBoolean("installAllowed"))
    }

    @Test fun networkSummaryAddsOnlyCoarseObservations() {
        val evidence = Evidence().apply {
            reason = Evidence.Reason.IPV4_WRONG_RANGE
            ethernet = true
            route = false
        }
        fun export() = JSONObject(evidence.json("0.1.0-beta.11-lab", 36, true))
        val legacy = export()
        val link = LinkSummary(LinkSummary.Transport.TETHER_CANDIDATE, LinkSummary.Iface.ETH,
            LinkSummary.Range.PRIVATE_172, 28, LinkSummary.Detail.DIRECT_ONLY)
        evidence.linkSummary = link
        val extended = export()
        assertEquals(setOf("networkTransport", "interfaceClass", "ipv4Range", "ipv4Prefix", "networkDetail"),
            extended.keys().asSequence().toSet() - legacy.keys().asSequence().toSet())
        assertEquals("TETHER_CANDIDATE", extended.getString("networkTransport"))
        assertEquals("ETH", extended.getString("interfaceClass"))
        assertEquals("PRIVATE_172", extended.getString("ipv4Range"))
        assertEquals(28, extended.getInt("ipv4Prefix"))
        assertEquals("DIRECT_ONLY", extended.getString("networkDetail"))
        for (field in legacy.keys()) assertEquals(field, legacy.get(field), extended.get(field))
        evidence.linkSummary = link.copy(prefix = null)
        val unknownPrefix = export()
        assertTrue(unknownPrefix.has("ipv4Prefix"))
        assertTrue(unknownPrefix.isNull("ipv4Prefix"))
        assertThrows(IllegalArgumentException::class.java) { link.copy(prefix = -1) }
        assertThrows(IllegalArgumentException::class.java) { link.copy(prefix = 33) }
    }
}
