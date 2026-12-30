package org.id4.studio

import android.content.DialogInterface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LaunchTest {
    @Test @Config(qualifiers = "fr") fun frenchDemo() {
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        org.junit.Assert.assertEquals("Démo hors ligne", screen.getString(R.string.demo))
        exercise(screen)
    }

    @Test fun demoRecovery() {
        exercise(Robolectric.buildActivity(MainActivity::class.java).setup().get())
    }

    private fun exercise(screen: MainActivity) {
        fun walk(v: View): List<View> = if (v is ViewGroup)
            (0 until v.childCount).flatMap { walk(v.getChildAt(it)) } else listOf(v)
        fun find(id: Int) = walk(screen.window.decorView).filterIsInstance<TextView>()
            .first { it.text.toString() == screen.getString(id) }
        fun tap(id: Int, confirm: Boolean) {
            find(id).performClick()
            val dialog = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
            dialog.getButton(if (confirm) DialogInterface.BUTTON_POSITIVE else DialogInterface.BUTTON_NEGATIVE)
                .performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        find(R.string.locked)
        find(R.string.demo).performClick()
        tap(R.string.install, false)
        find(R.string.empty)
        tap(R.string.drop, true)
        find(R.string.interrupted)
        tap(R.string.recover, true)
        tap(R.string.install, true)
        find(R.string.installed)
        tap(R.string.remove, true)
        find(R.string.empty)
        tap(R.string.restore, true)
        find(R.string.installed)
    }
}
