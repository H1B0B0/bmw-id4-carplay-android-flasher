// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.app.Activity
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
class StudioDiagnosticsTest {
    @Test fun leavingAnUnleasedScreenDiscardsALateIdentityAndRequiresNewLinkCheck() {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        try {
            val screen = Screen(controller.get())
            screen.activity.diagnostics = Fixture().apply {
                beforeReply = {
                    entered.countDown()
                    check(release.await(8, TimeUnit.SECONDS))
                }
            }
            screen.tap(R.string.enet)
            screen.gateway().setText(GATEWAY)
            screen.tap(R.string.enet_start)
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            controller.pause().stop().restart().start().resume().visible()
            release.countDown()
            screen.await(R.string.lease_released)
            assertTrue(screen.gateway().text.isNullOrEmpty())
            assertNull(screen.find(R.string.review_profile))
            assertNull(screen.find(R.string.report))
            assertFalse(requireNotNull(screen.find(R.string.enet_start)).isEnabled)
            screen.tap(R.string.link)
            screen.await(R.string.route)
            assertTrue(requireNotNull(screen.find(R.string.enet_start)).isEnabled)
        } finally {
            release.countDown()
            controller.pause().stop().destroy()
        }
    }

    @Test fun discoveryStaysInStudioAndDoesNotReadBeforeConfirmation() = withScreen { screen, diagnostic ->
        screen.tap(R.string.link)
        screen.await(R.string.route)
        assertEquals(1, diagnostic.linkCalls.get())
        assertNull(screen.find(R.string.report))
        assertNull(screen.find(R.string.review_profile))

        screen.tap(R.string.find_gateway)
        assertEquals(screen.activity.getString(R.string.discovery_consent), screen.dialogMessage())
        assertEquals(0, diagnostic.discoveryCalls.get())
        screen.dialogButton(DialogInterface.BUTTON_NEGATIVE)
        assertEquals(0, diagnostic.discoveryCalls.get())
        assertTrue(screen.gateway().text.isNullOrEmpty())

        screen.tap(R.string.find_gateway)
        screen.dialogButton(DialogInterface.BUTTON_POSITIVE)
        screen.await(R.string.suggested)
        assertEquals(GATEWAY, screen.gateway().text.toString())
        assertEquals(1, diagnostic.discoveryCalls.get())
        assertEquals(0, diagnostic.identityCalls.get())
        assertNull(screen.find(R.string.report))

        val software = "NBTevo_Z67890A"
        diagnostic.reply = identity("HU_NBT2", software)
        screen.tap(R.string.enet_start)
        screen.await(R.string.family_only)
        assertEquals(1, diagnostic.identityCalls.get())
        screen.tap(R.string.review_profile)
        assertNotNull(screen.find(R.string.report_evo))
        assertEquals(software, screen.gateway().text.toString())
        assertFalse(screen.gateway().isEnabled)
        assertNull(shadowOf(screen.activity).nextStartedActivity)
    }

    @Test fun classicObservationOpensTheClassicProfileReview() = withScreen { screen, diagnostic ->
        screen.gateway().setText(GATEWAY)
        screen.tap(R.string.enet_start)
        screen.await(R.string.family_only)
        screen.tap(R.string.review_profile)
        assertNotNull(screen.find(R.string.report_classic))
        assertTrue(screen.gateway().text.isNullOrEmpty())
        screen.tap(R.string.review_profile)
        assertNotNull(screen.find(R.string.profile_classic))
        assertNotNull(screen.find(R.string.lab_lock))
        assertEquals(1, diagnostic.identityCalls.get())
        assertNull(shadowOf(screen.activity).nextStartedActivity)
    }

    @Test fun aLinkRetryReplacesThePreviousFamilyWithAnExportableNoIpv4Report() = withScreen { screen, diagnostic ->
        screen.gateway().setText("192.0.2.1")
        screen.tap(R.string.enet_start)
        screen.await(R.string.no_gateway)
        assertEquals(0, diagnostic.identityCalls.get())
        assertNull(screen.find(R.string.review_profile))

        screen.gateway().setText(GATEWAY)
        assertNull(screen.find(R.string.report))
        diagnostic.reply = identity("HU_NBT2", "NBTevo_Z67890A")
        screen.tap(R.string.enet_start)
        screen.await(R.string.family_only)
        assertNotNull(screen.find(R.string.review_profile))
        assertEquals(1, diagnostic.identityCalls.get())

        diagnostic.linkIssue = R.string.no_ip
        screen.tap(R.string.link)
        assertNull(screen.find(R.string.review_profile))
        screen.await(R.string.no_ip)
        val report = screen.export()
        assertEquals("NO_IPV4", report.getString("reason"))
        assertEquals("UNKNOWN", report.getString("type"))
        assertEquals("INSUFFICIENT", report.getString("evidence"))
        assertTrue(report.getBoolean("ethernet"))
        assertFalse(report.getBoolean("route"))
        assertTrue(report.isNull("firmware"))
        assertFalse(report.toString().contains(GATEWAY))
        assertNull(screen.find(R.string.review_profile))

        diagnostic.linkIssue = null
        screen.tap(R.string.link)
        assertNull(screen.find(R.string.report))
        screen.await(R.string.route)
        assertNull(screen.find(R.string.report))
    }

    private fun withScreen(test: (Screen, Fixture) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val activity = controller.get()
            val diagnostic = Fixture()
            activity.diagnostics = diagnostic
            val screen = Screen(activity)
            screen.tap(R.string.enet)
            assertNotNull(screen.find(R.string.enet_start))
            assertNull(shadowOf(activity).nextStartedActivity)
            test(screen, diagnostic)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Fixture : Diagnostics {
        val linkCalls = AtomicInteger()
        val discoveryCalls = AtomicInteger()
        val identityCalls = AtomicInteger()
        var linkIssue: Int? = null
        var reply = identity("HU_NBT")
        var beforeReply: () -> Unit = {}
        override fun checkLocalLink() {
            linkCalls.incrementAndGet()
            linkIssue?.let { throw LinkIssue(it) }
        }
        override fun discover(): String {
            discoveryCalls.incrementAndGet()
            return GATEWAY
        }
        override fun identify(gateway: String): EnetIdentity {
            assertEquals(GATEWAY, gateway)
            identityCalls.incrementAndGet()
            beforeReply()
            return reply
        }
        override fun available() = error("Unexpected SSH check")
        override fun inspect(pin: String, password: ByteArray) = error("Unexpected SSH inspection")
    }

    private class Screen(val activity: ProfileActivity) {
        private fun texts(view: View = activity.window.decorView): Sequence<TextView> =
            when (view) {
                is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
                is TextView -> sequenceOf(view).filter { it.isShown }
                else -> emptySequence()
            }

        fun find(id: Int) = texts().firstOrNull { it.text.toString() == activity.getString(id) }
        fun tap(id: Int) = requireNotNull(texts().firstOrNull {
            it.isClickable && it.text.toString() == activity.getString(id)
        }) { activity.getString(id) }.performClick()
        fun gateway() = texts().filterIsInstance<EditText>().single()

        fun await(id: Int) {
            repeat(500) {
                shadowOf(Looper.getMainLooper()).idle()
                if (find(id) != null) return
                Thread.sleep(10)
            }
            fail("Missing ${activity.getString(id)}")
        }

        private fun dialog() = ShadowDialog.getLatestDialog() as AlertDialog
        fun dialogMessage() = requireNotNull(
            dialog().findViewById<TextView>(android.R.id.message)).text.toString()

        fun dialogButton(which: Int) {
            dialog().getButton(which).performClick()
            shadowOf(Looper.getMainLooper()).idle()
        }

        fun export(): JSONObject {
            tap(R.string.report)
            val preview = dialogMessage().substringAfter("\n\n")
            dialogButton(DialogInterface.BUTTON_NEGATIVE)
            assertNull(shadowOf(activity).nextStartedActivityForResult)
            tap(R.string.report)
            dialogButton(DialogInterface.BUTTON_POSITIVE)
            val picker = shadowOf(activity).nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.action)
            assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
            assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE))
            assertEquals("application/json", picker.type)
            val uri = Uri.parse("content://fixture/diagnostic.json")
            val output = ByteArrayOutputStream()
            shadowOf(activity.contentResolver).registerOutputStream(uri, output)
            shadowOf(activity).receiveResult(picker, Activity.RESULT_OK, Intent().setData(uri))
            await(R.string.saved)
            val json = output.toString(Charsets.UTF_8.name())
            assertEquals(preview, json)
            return JSONObject(json).also {
                assertEquals("id4-compatibility/2", it.getString("schema"))
                assertFalse(it.getBoolean("installAllowed"))
            }
        }
    }

    private companion object {
        const val GATEWAY = "169.254.5.8"

        fun identity(name: String, version: String? = null): EnetIdentity {
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { frames ->
                fun writeField(field: Int, value: String) {
                    val content = value.toByteArray(Charsets.US_ASCII)
                    frames.writeInt(5 + content.size)
                    frames.writeShort(1)
                    frames.write(byteArrayOf(0x63, 0xf4.toByte(), 0x62, 0xf1.toByte(), field.toByte()))
                    frames.write(content)
                }
                writeField(0x97, name)
                version?.let { writeField(0x89, it) }
            }
            return EnetIdentity.identify(bytes.toByteArray().inputStream(), ByteArrayOutputStream())
        }
    }
}
