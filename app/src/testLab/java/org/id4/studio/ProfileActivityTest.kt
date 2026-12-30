package org.id4.studio

import android.app.Activity
import android.content.ComponentName
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileActivityTest {
    @Test fun labLauncherOpensProfileAndKeepsDiagnosticsInternal() {
        val context = RuntimeEnvironment.getApplication()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(context.packageName)
        val activities = context.packageManager.queryIntentActivities(launcher, 0).map { it.activityInfo }
        assertEquals(listOf(ProfileActivity::class.java.name), activities.map { it.name })
        assertTrue(activities.single().exported)
        val diagnostics = ComponentName(context, MainActivity::class.java)
        assertFalse(context.packageManager.getActivityInfo(diagnostics, 0).exported)

        withScreen { screen ->
            assertNotNull(screen.find(R.string.offline_profile))
            screen.tap(R.string.enet)
            assertNull(shadowOf(screen.activity).nextStartedActivity)
            assertNotNull(screen.find(R.string.link))
            assertNotNull(screen.find(R.string.find_gateway))
            assertNotNull(screen.find(R.string.enet_start))
            assertNull(screen.find(R.string.read))
        }
    }

    @Test fun manualProfilesOnlyExposeTheMatchingCatalog() = withScreen { screen ->
        val cases = listOf(
            Triple(" NBT_A12345Z ", R.string.hmi_4, R.string.profile_classic),
            Triple("NBTevo_Z67890A", R.string.hmi_4, R.string.profile_id4),
            Triple("NBTevo_Z67890A", R.string.hmi_5, R.string.profile_id5),
            Triple("NBTevo_Z67890A", R.string.hmi_6, R.string.profile_id6),
            Triple("NBTevo_Z67890A", R.string.hmi_unsure, R.string.profile_evo_only),
            Triple("", R.string.hmi_4, R.string.profile_missing),
            Triple("", R.string.hmi_6, R.string.profile_missing),
            Triple("NBT_A12345Z", R.string.hmi_5, R.string.profile_conflict),
            Triple("NBT_A12345Z", R.string.hmi_6, R.string.profile_conflict),
            Triple("NBT_A12345Z extra", R.string.hmi_4, R.string.profile_invalid)
        )
        for ((firmware, hmi, result) in cases) {
            screen.tap(R.string.enter_version)
            val entry = screen.version()
            assertTrue(entry.text.isNullOrEmpty())
            assertTrue((screen.find(R.string.hmi_unsure) as RadioButton).isChecked)
            entry.setText(firmware)
            screen.tap(hmi)
            screen.tap(R.string.review_profile)
            assertTrue(entry.text.isNullOrEmpty())
            assertNotNull(screen.find(result))
            assertNotNull(screen.find(R.string.lab_lock))
            assertEquals(result == R.string.profile_id4, screen.find(R.string.review_inventory) != null)
            if (result == R.string.profile_id4) {
                screen.tap(R.string.review_inventory)
                screen.await(R.string.plan_detail)
                val androidAuto = screen.inventoryPaths(9)
                assertTrue(androidAuto.all { it.startsWith("NbtAad4/") && !it.contains("carplay", true) })
                screen.tap(R.string.add_carplay)
                val combined = screen.inventoryPaths(16)
                assertTrue(combined.containsAll(androidAuto))
                assertTrue("NbtCarPlay4/NbtCarPlay4.manifest" in combined)
                assertTrue(combined.none { it.contains("wifi", true) })
                screen.tap(R.string.profile_result)
            }
            screen.tap(R.string.restart_profile)
            assertNull(screen.find(R.string.profile_session))
        }
        assertNull(shadowOf(screen.activity).nextStartedActivity)
    }

    @Test fun activityRecreationClearsTheSelectedTarget() {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val before = Screen(controller.get())
            before.tap(R.string.enter_version)
            before.version().setText("NBT_A12345Z")
            before.tap(R.string.hmi_4)
            before.tap(R.string.review_profile)
            assertNotNull(before.find(R.string.profile_classic))
            val after = Screen(controller.recreate().get())
            assertNull(after.find(R.string.profile_session))
            assertNull(after.find(R.string.profile_classic))
            after.tap(R.string.enter_version)
            assertTrue(after.version().text.isNullOrEmpty())
            assertTrue((after.find(R.string.hmi_unsure) as RadioButton).isChecked)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun importsNoIpv4ReportThroughTheLocalAndroidPicker() = withScreen { screen ->
        val activity = screen.activity
        val uri = Uri.parse("content://fixture/diagnostic.json")
        val report = System.getenv("NBT_NO_IPV4_FIXTURE")?.let { java.io.File(it).readText() } ?: Evidence().apply {
            reason = Evidence.Reason.NO_IPV4
            ethernet = true
            route = false
        }.json("0.1.0-beta.4-lab", 34, false)
        shadowOf(activity.contentResolver).registerInputStream(uri, report.byteInputStream())

        screen.tap(R.string.import_report)
        val started = shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, started.action)
        assertEquals("application/json", started.type)
        assertTrue(started.hasCategory(Intent.CATEGORY_OPENABLE))
        assertTrue(started.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
        shadowOf(activity).receiveResult(started, Activity.RESULT_OK, Intent().setData(uri))
        screen.await(R.string.report_no_ip)
        assertTrue(screen.version().text.isNullOrEmpty())
        screen.tap(R.string.hmi_4)
        screen.tap(R.string.review_profile)
        assertNotNull(screen.find(R.string.profile_missing))
        assertNotNull(screen.find(R.string.from_incomplete))
        assertNull(screen.find(R.string.review_inventory))
    }

    private fun withScreen(test: (Screen) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            test(Screen(controller.get()))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Screen(val activity: ProfileActivity) {
        fun find(id: Int) = texts(activity.window.decorView)
            .firstOrNull { it.text.toString() == activity.getString(id) }

        fun tap(id: Int) {
            val button = texts(activity.window.decorView).firstOrNull {
                it.isClickable && it.text.toString() == activity.getString(id)
            }
            requireNotNull(button) { activity.getString(id) }.performClick()
        }

        fun version() = texts(activity.window.decorView).filterIsInstance<EditText>().single()

        fun await(id: Int) {
            repeat(1000) {
                shadowOf(Looper.getMainLooper()).idle()
                if (find(id) != null) return
                Thread.sleep(10)
            }
            fail("Missing ${activity.getString(id)}")
        }

        fun inventoryPaths(count: Int): Set<String> {
            tap(R.string.plan_detail)
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            val message = requireNotNull(dialog.findViewById<TextView>(android.R.id.message)).text.toString()
            val sections = message.split("\n\nSHA-256 · ZIP\n")
            assertEquals(2, sections.size)
            assertEquals(Catalog.AACP.digest, sections.last())
            val lines = sections.first().lines()
            assertEquals(count, lines.size)
            val paths = lines.toSet()
            assertEquals(count, paths.size)
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            return paths
        }

        private fun texts(view: View): Sequence<TextView> = when (view) {
            is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
            is TextView -> sequenceOf(view)
            else -> emptySequence()
        }
    }
}
