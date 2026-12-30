// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Id4PlanTest {
    @Test fun launcherShowsSelectionSizeAndPendingChecksForBothPlans() = withScreen { screen ->
        screen.tap(R.string.enter_version)
        texts(screen.window.decorView).filterIsInstance<EditText>().single().setText("NBTevo_Z67890A")
        screen.tap(R.string.hmi_4)
        screen.tap(R.string.review_profile)
        screen.tap(R.string.review_inventory)
        screen.awaitAction(R.string.id4_plan_open)

        val report = ModuleAudit(screen).embedded()
        for (includeCarPlay in listOf(false, true)) {
            if (includeCarPlay) screen.tap(R.string.add_carplay)
            screen.tap(R.string.id4_plan_open)
            val dialog = latestDialog()
            val message = dialog.message()
            val selection = screen.getString(if (includeCarPlay) R.string.pair else R.string.aa_name)
            val count = if (includeCarPlay) 16 else 9
            val expectedSpace = report.plan(includeCarPlay).sumOf { it.size } / 1024 + 1025
            assertTrue(message.contains(screen.getString(R.string.id4_plan_selection, selection, count)))
            assertTrue(message.contains(screen.getString(R.string.id4_plan_space, expectedSpace)))
            for (check in listOf(R.string.id4_plan_incomplete, R.string.id4_plan_evo,
                    R.string.id4_plan_interface, R.string.id4_plan_decoder, R.string.id4_plan_bluetooth,
                    R.string.id4_plan_slots, R.string.id4_plan_backup, R.string.id4_plan_free)) {
                assertTrue(screen.getString(check), message.contains(screen.getString(check)))
            }
            val hasAppleCheck = message.contains(screen.getString(R.string.id4_plan_apple))
            if (includeCarPlay) assertTrue(hasAppleCheck) else assertFalse(hasAppleCheck)
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test fun emptyFileSelectionShowsSpaceUnavailable() = withScreen { screen ->
        Id4Plan.show(screen, ModuleAudit.Report(0, 0, "", emptyList()), includeCarPlay = false)
        val dialog = latestDialog()
        val message = dialog.message()
        assertTrue(message.contains(screen.getString(R.string.id4_plan_space_unavailable)))
        assertTrue(message.contains(screen.getString(R.string.id4_plan_incomplete)))
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun latestDialog(): AlertDialog = (ShadowDialog.getLatestDialog() as AlertDialog)
        .also { assertTrue(it.isShowing) }

    private fun AlertDialog.message() =
        requireNotNull(findViewById<TextView>(android.R.id.message)).text.toString()

    private fun withScreen(test: (ProfileActivity) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            test(controller.get())
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun ProfileActivity.action(id: Int) = texts(window.decorView)
        .firstOrNull { it.isClickable && it.text.toString() == getString(id) }

    private fun ProfileActivity.tap(id: Int) {
        val view = requireNotNull(action(id)) { getString(id) }
        if (view is CompoundButton) {
            val before = view.isChecked
            view.performClick()
            assertTrue("Selection did not change: " + getString(id), before != view.isChecked)
        } else {
            assertTrue("Click not handled: " + getString(id), view.performClick())
        }
    }

    private fun ProfileActivity.awaitAction(id: Int) {
        repeat(1000) {
            shadowOf(Looper.getMainLooper()).idle()
            if (action(id) != null) return
            Thread.sleep(10)
        }
        fail("Missing " + getString(id))
    }

    private fun texts(view: View): Sequence<TextView> = when (view) {
        is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
        is TextView -> sequenceOf(view)
        else -> emptySequence()
    }
}
