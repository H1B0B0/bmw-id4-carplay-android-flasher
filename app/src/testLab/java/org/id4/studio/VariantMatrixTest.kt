// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.id4.studio.EnetIdentity.Family
import org.id4.studio.Evidence.Reason
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VariantMatrixTest {
    @Test fun classicEnetReportRoutesToTheClassicBenchUnlessHmiConflicts() = withScreen { screen ->
        val report = fixture(Family.CLASSIC, Reason.CLASSIC)
        screen.checkRoute(report, R.string.report_classic, R.string.hmi_unsure, ProfileCatalog.NBT)
        screen.checkRoute(report, R.string.report_classic, R.string.hmi_4, ProfileCatalog.NBT)
        screen.checkRoute(report, R.string.report_classic, R.string.hmi_5, ProfileCatalog.DISAGREEMENT)
        screen.checkRoute(report, R.string.report_classic, R.string.hmi_6, ProfileCatalog.DISAGREEMENT)
    }

    @Test fun evoEnetReportRoutesByDeclaredHmiWithOrWithoutAFirmwareTag() = withScreen { screen ->
        val expected = listOf(
            R.string.hmi_unsure to ProfileCatalog.EVO_ONLY,
            R.string.hmi_4 to ProfileCatalog.EARLY_EVO,
            R.string.hmi_5 to ProfileCatalog.EVO_FIVE,
            R.string.hmi_6 to ProfileCatalog.EVO_SIX
        )
        for (firmware in listOf(null, "NBTevo_Z67890A")) {
            val report = fixture(Family.EVO, Reason.EVO_UNCONFIRMED, firmware)
            for ((hmi, catalog) in expected) {
                screen.checkRoute(report, R.string.report_evo, hmi, catalog, firmware)
            }
        }
    }

    @Test fun noIpv4ReportStaysUnresolvedEvenWithADeclaredHmi() = withScreen { screen ->
        val report = fixture(Family.UNKNOWN, Reason.NO_IPV4)
        for (hmi in listOf(R.string.hmi_4, R.string.hmi_5, R.string.hmi_6)) {
            screen.checkRoute(report, R.string.report_no_ip, hmi, ProfileCatalog.MISSING)
        }
    }

    private fun fixture(family: Family, why: Reason, firmware: String? = null): String {
        val report = Evidence().apply {
            this.family = family
            reason = why
            version = firmware
            ethernet = true
            route = why != Reason.NO_IPV4
        }.json("0.1.0-beta.4-lab", 34, false)
        val json = JSONObject(report)
        assertEquals("id4-compatibility/2", json.getString("schema"))
        assertEquals(false, json.get("installAllowed"))
        assertTrue(json.isNull("activeHmi"))
        return report
    }

    private fun withScreen(test: (Screen) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            test(Screen(controller.get()))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Screen(private val activity: ProfileActivity) {
        fun checkRoute(report: String, observation: Int, hmi: Int, catalog: ProfileCatalog,
                       firmware: String? = null) {
            val uri = Uri.parse("content://fixture/variant-report.json")
            shadowOf(activity.contentResolver).registerInputStream(uri, report.byteInputStream())
            tap(R.string.import_report)
            val picker = shadowOf(activity).nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.action)
            assertEquals("application/json", picker.type)
            assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
            shadowOf(activity).receiveResult(picker, Activity.RESULT_OK, Intent().setData(uri))
            await(observation)
            val version = texts(activity.window.decorView).filterIsInstance<EditText>().single()
            assertEquals(firmware.orEmpty(), version.text.toString())
            assertEquals(firmware == null, version.isEnabled)

            tap(hmi)
            tap(R.string.review_profile)
            assertNotNull(activity.getString(catalog.title), find(catalog.title))
            assertNotNull(find(catalog.detail))
            assertNotNull(find(R.string.lab_lock))
            assertNotNull(find(if (observation == R.string.report_no_ip) R.string.from_incomplete
                else R.string.from_report))
            assertEquals(catalog == ProfileCatalog.NBT, find(R.string.bench_open) != null)
            assertEquals(catalog == ProfileCatalog.NBT, find(R.string.audit_classic_zip) != null)
            assertEquals(catalog == ProfileCatalog.EARLY_EVO, find(R.string.review_inventory) != null)
            assertEquals(catalog.module != null, find(R.string.module_source) != null)
            tap(R.string.restart_profile)
        }

        private fun find(id: Int) = texts(activity.window.decorView)
            .firstOrNull { it.text.toString() == activity.getString(id) }

        private fun tap(id: Int) {
            val button = texts(activity.window.decorView).firstOrNull {
                it.isClickable && it.text.toString() == activity.getString(id)
            }
            requireNotNull(button) { activity.getString(id) }.performClick()
        }

        private fun await(id: Int) {
            repeat(1000) {
                shadowOf(Looper.getMainLooper()).idle()
                if (find(id) != null) return
                Thread.sleep(10)
            }
            fail("Missing ${activity.getString(id)}")
        }

        private fun texts(view: View): Sequence<TextView> = when (view) {
            is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
            is TextView -> sequenceOf(view)
            else -> emptySequence()
        }
    }
}
