// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.net.Inet4Address
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenReferenceActivityTest {
    @Test fun previousIsolationReportOffersRetryWithoutStartingItAndKeepsDetailOnExport() = withScreen {
        val original = Evidence().apply {
            reason = Evidence.Reason.ROUTE
            ethernet = true
            route = false
            linkSummary = LinkSummary(LinkSummary.Transport.TETHER_CANDIDATE, LinkSummary.Iface.ETH,
                LinkSummary.Range.PRIVATE_10, 24, LinkSummary.Detail.ISOLATION)
        }.json("0.1.0-beta.11-lab", 36, true)
        importReport(JSONObject(original), R.string.cable_isolate)
        assertNotNull(find(R.string.connect_cable))
        assertNull(find(R.string.report_classic))
        version().setText("NBT_L15325B")
        tap(R.string.review_profile)
        val preview = export().substringAfterLast("\n\n")
        val json = JSONObject(preview)
        assertEquals("0.1.0-beta.11-lab", json.getString("app"))
        assertEquals(36, json.getInt("androidApi"))
        assertEquals("ISOLATION", json.getString("networkDetail"))
        assertFalse(json.getBoolean("route"))
        assertReference(preview, "NBT_L15325B", "UNKNOWN", "ROUTE")
    }

    @Test fun legacyEthernetInternetReportStillDisplaysItsOriginalReason() = withScreen {
        val link = LinkSummary(LinkSummary.Transport.TETHER_CANDIDATE, LinkSummary.Iface.ETH,
            LinkSummary.Range.PRIVATE_10, 24, LinkSummary.Detail.NET_ETH_INTERNET)
        val json = Evidence().apply {
            reason = Evidence.Reason.ROUTE
            ethernet = true
            route = false
            linkSummary = link
        }.json("0.1.0-beta.13-lab", 36, true)
        importReport(JSONObject(json), R.string.cable_net_internet)
        assertNull(find(R.string.find_gateway))
        assertNull(find(R.string.enet_start))
        assertTrue(version().text.isNullOrEmpty())
        version().setText("NBT_A12345Z")
        tap(R.string.review_profile)
        val preview = export().substringAfterLast("\n\n")
        assertReference(preview, "NBT_A12345Z", "UNKNOWN", "ROUTE")
        val report = ProfileReport.read(preview.byteInputStream())
        assertEquals(link, report.link)
        assertEquals(true, report.ethernet)
        assertEquals(false, report.route)
        assertNull(report.firmware)
    }

    @Test fun beta12TetheredRouteReportShowsTheCorrectDetailAndPreservesItOnExport() {
        val cases = listOf(
            LinkSummary.Detail.OTHER_NETWORK to R.string.cable_other,
            LinkSummary.Detail.NET_MOBILE_ROUTE to R.string.cable_mobile_route,
            LinkSummary.Detail.NET_METADATA to R.string.cable_net_metadata,
        )
        for ((detail, message) in cases) withScreen {
            val original = Evidence().apply {
                reason = Evidence.Reason.ROUTE
                ethernet = true
                route = false
                linkSummary = LinkSummary(LinkSummary.Transport.TETHER_CANDIDATE, LinkSummary.Iface.ETH,
                    LinkSummary.Range.PRIVATE_10, 24, detail)
            }.json("0.1.0-beta.12-lab", 36, true)
            importReport(JSONObject(original), message)
            assertNotNull(find(R.string.connect_cable))
            assertNull(find(R.string.report_classic))
            assertNull(find(R.string.enet_start))
            val input = version()
            assertTrue(input.isEnabled)
            assertTrue(input.text.isNullOrEmpty())
            input.setText("NBT_A12345Z")
            tap(R.string.review_profile)
            assertNotNull(find(R.string.profile_classic))
            assertNotNull(find(R.string.from_incomplete))

            val preview = export().substringAfterLast("\n\n")
            assertReference(preview, "NBT_A12345Z", "UNKNOWN", "ROUTE")
            val report = JSONObject(preview)
            assertEquals("0.1.0-beta.12-lab", report.getString("app"))
            assertEquals(36, report.getInt("androidApi"))
            assertEquals("INSUFFICIENT", report.getString("evidence"))
            assertTrue(report.getBoolean("ethernet"))
            assertFalse(report.getBoolean("route"))
            assertEquals(detail.name, report.getString("networkDetail"))
            assertEquals("TETHER_CANDIDATE", report.getString("networkTransport"))
            assertEquals("ETH", report.getString("interfaceClass"))
            assertEquals("PRIVATE_10", report.getString("ipv4Range"))
            assertEquals(24, report.getInt("ipv4Prefix"))
        }
    }

    @Test fun oldRangeErrorShowsSharedCableFailureButPreservesOriginalReason() {
        for ((detail, message) in listOf(LinkSummary.Detail.ISOLATION to R.string.cable_isolate,
            LinkSummary.Detail.CABLE_ROUTE to R.string.cable_route,
            LinkSummary.Detail.DIRECT_ONLY to R.string.link_wrong_ip)) withScreen {
            val original = Evidence().apply {
                reason = Evidence.Reason.IPV4_WRONG_RANGE
                ethernet = true
                route = false
                linkSummary = LinkSummary(LinkSummary.Transport.TETHER_CANDIDATE, LinkSummary.Iface.ETH,
                    LinkSummary.Range.PRIVATE_10, 24, detail)
            }.json("0.1.0-beta.11-lab", 36, true)
            importReport(JSONObject(original), message)
            version().setText("NBT_L15325B")
            tap(R.string.review_profile)
            assertReference(export(), "NBT_L15325B", "UNKNOWN", "IPV4_WRONG_RANGE")
        }
    }

    @Test fun classicEnetReportKeepsObservedFamilyAndExportsManualReferenceSeparately() = withScreen {
        importClassicReport()
        assertNull(find(R.string.link_wrong_ip))
        assertFalse(visibleText().any { it.contains(IMPORT_MARKER) || it.contains(VIN_PLACEHOLDER) })
        val input = version()
        assertTrue(input.isEnabled)
        assertTrue(input.text.isNullOrEmpty())
        input.setText("nbt_l15325b")
        tap(R.string.review_profile)
        assertTrue(input.text.isNullOrEmpty())
        assertNotNull(find(R.string.profile_classic))
        assertNotNull(find(R.string.from_report))
        assertNotNull(find(R.string.lab_lock))

        assertReference(export(), reference = "NBT_L15325B", type = "CLASSIC", reason = "CLASSIC")
    }

    @Test fun offlineEvoReferenceChoosesLocalProfileWithoutClaimingObservedFirmware() = withScreen {
        tap(R.string.enter_version)
        version().setText("NBTevo_E15413A")
        tap(R.string.hmi_4)
        tap(R.string.review_profile)
        assertNotNull(find(R.string.profile_id4))
        assertNotNull(find(R.string.from_screen))
        assertNotNull(find(R.string.lab_lock))

        assertReference(export(), reference = "NBTevo_E15413A", type = "UNKNOWN", reason = "SCREEN_ONLY")
    }

    @Test fun referenceFromDifferentFamilyDoesNotOfferExport() = withScreen {
        importClassicReport()
        version().setText("NBTevo_E15413A")
        tap(R.string.review_profile)
        assertNotNull(find(R.string.profile_conflict))
        assertNull(find(R.string.export_reference))
    }

    @Test fun vinShapedTextIsNotAcceptedAsReference() = withScreen {
        tap(R.string.enter_version)
        val input = version()
        input.setText(VIN_PLACEHOLDER)
        tap(R.string.review_profile)
        assertTrue(input.text.isNullOrEmpty())
        assertNotNull(find(R.string.profile_invalid))
        assertNull(find(R.string.export_reference))
        assertFalse(visibleText().any { it.contains(VIN_PLACEHOLDER) })
    }

    private fun assertReference(body: String, reference: String, type: String, reason: String) {
        assertFalse(body.contains(IMPORT_MARKER))
        assertFalse(body.contains(VIN_PLACEHOLDER))
        val report = JSONObject(body.substring(body.indexOf('{')))
        assertFalse(report.keys().asSequence().any { it.equals("vin", ignoreCase = true) })
        assertEquals("id4-compatibility/2", report.getString("schema"))
        assertEquals(reference, report.getString("screenReference"))
        assertEquals(JSONObject.NULL, report.get("firmware"))
        assertEquals(type, report.getString("type"))
        assertEquals(reason, report.getString("reason"))
        assertFalse(report.getBoolean("installAllowed"))
        for (field in listOf("sshGreeting", "hostKeyMatched", "authenticated")) {
            assertTrue(report.isNull(field))
        }
    }

    private fun withScreen(test: Screen.() -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val activity = controller.get()
            val network = ForbiddenNetwork()
            activity.cablePort = network
            activity.diagnostics = network
            Screen(activity).test()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0, network.calls.get())
            assertNull(shadowOf(activity).nextStartedActivity)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class ForbiddenNetwork : CablePort, Diagnostics {
        val calls = AtomicInteger()

        private fun unexpected(): Nothing {
            calls.incrementAndGet()
            throw AssertionError("Offline reference flow attempted network diagnostics")
        }

        override fun check(call: EthernetCall): CableInterface? = unexpected()
        override fun privateCablePresent(): Boolean = unexpected()
        override fun discover(call: EthernetCall, cable: CableInterface): Inet4Address = unexpected()
        override fun identify(call: EthernetCall, cable: CableInterface, gateway: Inet4Address): EnetIdentity =
            unexpected()

        override fun discover(): String = unexpected()
        override fun identify(gateway: String): EnetIdentity = unexpected()
        override fun checkLocalLink(): Unit = unexpected()
        override fun available(): Unit = unexpected()
        override fun inspect(pin: String, password: ByteArray): Unit = unexpected()
    }

    private class Screen(private val activity: ProfileActivity) {
        fun importClassicReport() {
            val original = Evidence().apply {
                family = EnetIdentity.Family.CLASSIC
                reason = Evidence.Reason.CLASSIC
                ethernet = true
                route = true
            }.json("0.1.0-beta.12-lab", 34, false)
            val payload = JSONObject(original).put("summary", "$IMPORT_MARKER $VIN_PLACEHOLDER")
            importReport(payload, R.string.report_classic)
        }

        fun importReport(payload: JSONObject, message: Int) {
            val uri = pickerFixture(activity, "classic-enet.json", payload.toString().byteInputStream())
            tap(R.string.import_report)
            val shadow = shadowOf(activity)
            val picker = shadow.nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.action)
            assertEquals("application/json", picker.type)
            assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE))
            assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
            shadow.nextStartedActivity?.let { assertEquals(Intent.ACTION_OPEN_DOCUMENT, it.action) }
            shadow.receiveResult(picker, Activity.RESULT_OK, Intent().setData(uri))
            await(message)
        }

        fun version() = texts().filterIsInstance<EditText>().single()

        fun find(id: Int) = texts().firstOrNull { it.text.toString() == activity.getString(id) }

        fun visibleText() = texts().map { it.text.toString() }

        fun tap(id: Int) {
            val button = texts().firstOrNull { it.isClickable && it.text.toString() == activity.getString(id) }
            requireNotNull(button) { activity.getString(id) }.performClick()
        }

        fun export(): String {
            tap(R.string.export_reference)
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            return requireNotNull(dialog.findViewById<TextView>(android.R.id.message)).text.toString()
        }

        private fun await(id: Int) {
            repeat(400) {
                shadowOf(Looper.getMainLooper()).idle()
                if (find(id) != null) return
                Thread.sleep(10)
            }
            fail("Missing ${activity.getString(id)} on ${visibleText().toList()}")
        }

        private fun texts(view: View = activity.window.decorView): Sequence<TextView> = when {
            view.visibility != View.VISIBLE -> emptySequence()
            view is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
            view is TextView -> sequenceOf(view)
            else -> emptySequence()
        }
    }

    private companion object {
        const val IMPORT_MARKER = "IMPORTED_SUMMARY_MUST_STAY_PRIVATE"
        const val VIN_PLACEHOLDER = "ZZZ00000000000000"
    }
}
