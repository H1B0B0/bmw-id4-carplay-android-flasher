package org.id4.studio

import android.content.DialogInterface
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GuideTest {
    @Test fun english() = exercise()
    @Test @Config(qualifiers = "fr") fun french() = exercise()

    private fun exercise() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val screen = controller.get()
        val calls = mutableListOf<String>()
        var deny = true
        var secret: ByteArray? = null
        screen.diagnostics = object : Diagnostics {
            override fun discover(): String {
                calls.add("discover")
                return "169.254.2.7"
            }
            override fun identify(gateway: String): EnetIdentity {
                assertEquals("169.254.2.7",gateway)
                calls.add("identity")
                val reply = byteArrayOf(0,0,0,11,0,1,99,244.toByte(),98,241.toByte(),151.toByte()) +
                    "HU_NBT".toByteArray()
                return EnetIdentity.identify(reply.inputStream(),java.io.ByteArrayOutputStream())
            }
            override fun checkLocalLink() { calls.add("local") }
            override fun available() {
                calls.add("greeting")
                if (deny) throw IOException()
            }
            override fun inspect(pin: String, password: ByteArray) {
                calls.add("read")
                secret = password
            }
        }
        fun walk(v: View): List<View> = if (v is ViewGroup)
            (0 until v.childCount).flatMap { walk(v.getChildAt(it)) } else listOf(v)
        fun labels() = walk(screen.window.decorView).filterIsInstance<TextView>()
        fun find(id: Int) = labels().firstOrNull { it.text.toString() == screen.getString(id) }
        fun tap(id: Int) { requireNotNull(find(id)).performClick() }
        fun awaitText(id: Int) {
            repeat(200) {
                shadowOf(android.os.Looper.getMainLooper()).idle()
                if (find(id) != null) return
                Thread.sleep(10)
            }
            fail(screen.getString(id))
        }
        tap(R.string.enet)
        tap(R.string.enet_start)
        awaitText(R.string.no_gateway)
        assertTrue(calls.isEmpty())
        tap(R.string.home)
        tap(R.string.read)
        assertNull(find(R.string.authorized))
        tap(R.string.confirm_model)
        assertTrue(calls.isEmpty())
        tap(R.string.link)
        awaitText(R.string.learn)
        tap(R.string.learn)
        fun dialog(choice: Int) {
            val d = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
            d.getButton(choice).performClick()
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        dialog(DialogInterface.BUTTON_NEGATIVE)
        assertNull(shadowOf(screen).nextStartedActivity)
        tap(R.string.learn)
        dialog(DialogInterface.BUTTON_POSITIVE)
        val intent = shadowOf(screen).nextStartedActivity
        assertEquals("https://ssh.bavarian-aa.uk/", intent.dataString)
        assertNull(intent.extras)
        assertTrue(intent.selector!!.hasCategory(android.content.Intent.CATEGORY_APP_BROWSER))
        controller.pause().resume()
        assertEquals(listOf("local"), calls)
        assertNull(find(R.string.inspect))
        tap(R.string.authorized)
        awaitText(R.string.no_ssh)
        assertNull(find(R.string.inspect))
        deny = false
        tap(R.string.authorized)
        awaitText(R.string.inspect)
        tap(R.string.inspect)
        awaitText(R.string.missing)
        val fields = labels().filterIsInstance<EditText>()
        fields[0].setText("SHA256:" + "a".repeat(43))
        fields[1].setText("fixture")
        tap(R.string.inspect)
        awaitText(R.string.detected)
        assertTrue(secret!!.all { it == 0.toByte() })
        assertEquals(listOf("local", "greeting", "greeting", "read"), calls)
        assertNull(find(R.string.inspect))
        assertNotNull(find(R.string.closed))
        tap(R.string.report)
        dialog(DialogInterface.BUTTON_NEGATIVE)
        assertNull(shadowOf(screen).nextStartedActivity)
        tap(R.string.report)
        dialog(DialogInterface.BUTTON_POSITIVE)
        val save = shadowOf(screen).nextStartedActivity
        assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT, save.action)
        assertEquals("application/json",save.type)
        tap(R.string.home)
        assertNotNull(find(R.string.enet))
        tap(R.string.enet)
        tap(R.string.find_gateway)
        dialog(DialogInterface.BUTTON_NEGATIVE)
        assertFalse(calls.contains("discover"))
        tap(R.string.find_gateway)
        dialog(DialogInterface.BUTTON_POSITIVE)
        awaitText(R.string.suggested)
        assertEquals("discover",calls.last())
        assertFalse(calls.contains("identity"))
        tap(R.string.enet_start)
        awaitText(R.string.classic)
        assertNull(find(R.string.read))
        assertEquals("identity",calls.last())
        tap(R.string.home)
        tap(R.string.archive)
        awaitText(R.string.unchecked)
        assertNotNull(find(R.string.required))
        assertNull(shadowOf(screen).nextStartedActivity)
        var requests = 0
        screen.moduleSource = { requests++; throw Updates.NoInternet() }
        tap(R.string.prepare_phone)
        awaitText(R.string.no_internet)
        assertEquals(1,requests)
        assertNull(shadowOf(screen).nextStartedActivity)
        System.getProperty("id4.zip")?.let { path ->
            screen.moduleSource = { consume ->
                requests++
                java.io.File(path).inputStream().use(consume)
            }
            tap(R.string.prepare_phone)
            awaitText(R.string.add_carplay)
            assertEquals(2,requests)
            assertTrue(labels().any { it.text.startsWith("Android Auto\n9 ") })
            tap(R.string.add_carplay)
            assertTrue(labels().any { it.text.startsWith("Android Auto + CarPlay\n16 ") })
            tap(R.string.plan_detail)
            dialog(DialogInterface.BUTTON_POSITIVE)
            screen.onBackPressedDispatcher.onBackPressed()
            tap(R.string.archive)
            awaitText(R.string.add_carplay)
            assertEquals(2,requests)
            assertTrue(labels().any { it.text.startsWith("Android Auto + CarPlay\n16 ") })
            tap(R.string.forget)
            dialog(DialogInterface.BUTTON_NEGATIVE)
            assertNotNull(find(R.string.forget))
            tap(R.string.forget)
            dialog(DialogInterface.BUTTON_POSITIVE)
            awaitText(R.string.removed)
            assertTrue(find(R.string.add_carplay) == null)
            assertEquals(2,requests)
            assertNull(shadowOf(screen).nextStartedActivity)
        }
    }
}
