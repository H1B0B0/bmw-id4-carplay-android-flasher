package org.id4.studio

import android.app.Activity
import android.content.DialogInterface
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PackageScreenTest {
    @Test fun evoArchiveCanBeRestoredAfterActivityRecreationAndStaysSeparateFromClassic() =
        withActivity { controller ->
            val before = Screen(controller.get())
            before.openEvoVault()
            before.await(R.string.vault_empty)
            before.tap(R.string.vault_embed)
            before.await(R.string.vault_ready)
            before.makeBackupAndRemoveCopy()

            val after = Screen(controller.recreate().get())
            after.openClassicVault()
            after.await(R.string.vault_empty)
            after.expectAbsent(R.string.vault_ready, R.string.vault_backed, R.string.vault_restore)
            after.returnToIdentification()
            after.openEvoVault()
            after.restoreCopy()
        }

    @Test fun invalidZipIsRefusedAndDownloadCanBeCancelled() = withActivity { controller ->
        val screen = Screen(controller.get())
        screen.openClassicVault()
        screen.await(R.string.vault_empty)
        "invalid archive fixture".byteInputStream().use { input ->
            screen.chooseZip("invalid.zip", input)
            screen.await(R.string.vault_error, R.string.vault_empty)
        }
        screen.expectAbsent(R.string.vault_ready, R.string.vault_backed, R.string.vault_restore)
        val activity = shadowOf(screen.activity)
        activity.nextStartedActivity?.let { assertEquals(Intent.ACTION_OPEN_DOCUMENT, it.action) }
        screen.tap(R.string.vault_download)
        screen.dismissDialog(DialogInterface.BUTTON_NEGATIVE)
        screen.await(R.string.vault_empty)
        assertNull(activity.nextStartedActivity)
        verifyOfficialClassicZipWhenAvailable(screen)
    }

    @Test fun conflictingProfileCannotOpenTheVault() = withActivity { controller ->
        val screen = Screen(controller.get())
        screen.review("NBT_A12345Z", R.string.hmi_6)
        screen.await(R.string.profile_conflict)
        screen.expectAbsent(R.string.vault_open, R.string.vault_import, R.string.vault_download)
    }

    private fun verifyOfficialClassicZipWhenAvailable(screen: Screen) {
        val path = System.getenv("NBT_CLASSIC_ZIP")?.takeIf { it.isNotBlank() } ?: return
        val zip = File(path)
        assertTrue("NBT_CLASSIC_ZIP must refer to a local archive", zip.isFile)
        zip.inputStream().use { input ->
            screen.chooseZip("classic-reference.zip", input)
            screen.await(R.string.vault_ready)
        }
        screen.tap(R.string.trial_run)
        screen.await(R.string.trial_pass, R.string.vault_open)
        screen.expectAbsent(R.string.trial_fail)
        screen.tap(R.string.vault_open)
        screen.await(R.string.vault_ready)
        screen.makeBackupAndRemoveCopy()
        screen.restoreCopy()
        "invalid replacement fixture".byteInputStream().use { input ->
            screen.chooseZip("replacement.zip", input)
            screen.await(R.string.vault_error, R.string.vault_ready, R.string.vault_backed)
        }
    }

    private fun withActivity(test: (ActivityController<ProfileActivity>) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            test(controller)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Screen(val activity: ProfileActivity) {
        fun review(version: String, hmi: Int) {
            tap(R.string.enter_version)
            textViews(activity.window.decorView).filterIsInstance<EditText>().single().setText(version)
            tap(hmi)
            tap(R.string.review_profile)
        }

        fun openClassicVault() {
            review("NBT_A12345Z", R.string.hmi_4)
            await(R.string.profile_classic)
            tap(R.string.vault_open)
        }

        fun openEvoVault() {
            review("NBTevo_Z67890A", R.string.hmi_4)
            await(R.string.profile_id4)
            tap(R.string.vault_open)
        }

        fun returnToIdentification() {
            activity.onBackPressedDispatcher.onBackPressed()
            tap(R.string.clear_profile)
        }

        fun makeBackupAndRemoveCopy() {
            tap(R.string.vault_backup)
            await(R.string.vault_backed)
            tap(R.string.vault_remove)
            dismissDialog(DialogInterface.BUTTON_POSITIVE)
            await(R.string.vault_empty, R.string.vault_backed, R.string.vault_restore)
            expectAbsent(R.string.vault_ready)
        }

        fun restoreCopy() {
            await(R.string.vault_empty, R.string.vault_backed, R.string.vault_restore)
            tap(R.string.vault_restore)
            await(R.string.vault_ready, R.string.vault_backed)
        }

        fun chooseZip(name: String, input: InputStream) {
            val uri = pickerFixture(activity, name, input)
            tap(R.string.vault_import)
            val picker = shadowOf(activity).nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.action)
            assertEquals("application/zip", picker.type)
            assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE))
            assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
            shadowOf(activity).receiveResult(picker, Activity.RESULT_OK, Intent().setData(uri))
        }

        fun tap(id: Int) {
            requireNotNull(find(id, clickable = true)) { activity.getString(id) }.performClick()
        }

        fun dismissDialog(which: Int) {
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertTrue(dialog.isShowing)
            val button = requireNotNull(dialog.getButton(which))
            if (which == DialogInterface.BUTTON_POSITIVE) {
                assertEquals(activity.getString(android.R.string.ok), button.text.toString())
            }
            button.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
        }

        fun expectAbsent(vararg ids: Int) = ids.forEach { id ->
            assertNull(activity.getString(id), find(id))
        }

        fun await(vararg ids: Int) {
            repeat(1000) {
                shadowOf(Looper.getMainLooper()).idle()
                if (ids.all { find(it) != null }) return
                Thread.sleep(10)
            }
            fail("Missing on screen: " + ids.filter { find(it) == null }.joinToString { activity.getString(it) })
        }

        private fun find(id: Int, clickable: Boolean = false): TextView? =
            textViews(activity.window.decorView).firstOrNull {
                it.isShown && it.text.toString() == activity.getString(id) && (!clickable || it.isClickable)
            }

        private fun textViews(view: View): Sequence<TextView> = when (view) {
            is ViewGroup -> (0 until view.childCount).asSequence().flatMap { textViews(view.getChildAt(it)) }
            is TextView -> sequenceOf(view)
            else -> emptySequence()
        }
    }
}
