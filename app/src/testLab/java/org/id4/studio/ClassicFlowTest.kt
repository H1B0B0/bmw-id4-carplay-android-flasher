package org.id4.studio

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClassicFlowTest {
    @Test fun classicBenchRunsAllThreeScenariosWithAndWithoutCarPlay() = withScreen { screen ->
        screen.review("NBT_A12345Z", R.string.hmi_4)
        screen.expect(R.string.profile_classic)
        screen.tap(R.string.bench_open)
        assertFalse(screen.carPlayToggle().isChecked)

        screen.tap(R.string.bench_run)
        screen.expectBenchResults(R.string.aa_name)

        screen.tap(R.string.bench_again)
        screen.tap(R.string.add_carplay)
        assertTrue(screen.carPlayToggle().isChecked)
        screen.tap(R.string.bench_run)
        screen.expectBenchResults(R.string.pair)

        screen.tap(R.string.profile_result)
        screen.expect(R.string.profile_classic)
        assertNull(shadowOf(screen.activity).nextStartedActivity)
    }

    @Test fun classicZipPickerRejectsASyntheticLocalArchive() = withScreen { screen ->
        val activity = screen.activity
        val uri = Uri.parse("content://fixture/classic.zip")
        val archive = ByteArrayOutputStream()
        ZipOutputStream(archive).use { zip ->
            zip.putNextEntry(ZipEntry("fixture.txt"))
            zip.write("Synthetic test archive".toByteArray())
            zip.closeEntry()
        }
        shadowOf(activity.contentResolver).registerInputStream(uri, archive.toByteArray().inputStream())

        screen.review("NBT_A12345Z", R.string.hmi_4)
        screen.tap(R.string.audit_classic_zip)
        val picker = shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.action)
        assertEquals("application/zip", picker.type)
        assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE))
        assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))

        shadowOf(activity).receiveResult(picker, Activity.RESULT_OK, Intent().setData(uri))
        screen.await(R.string.audit_notice)
        screen.expect(R.string.audit_mismatch)
        screen.expect(R.string.lab_lock)
        assertNull(screen.find(R.string.audit_match))
        assertNull(screen.find(R.string.audit_unreadable))
        screen.tap(R.string.profile_result)
        screen.expect(R.string.profile_classic)
    }

    @Test fun evoAndConflictingProfilesHideTheClassicBenchAndZipPicker() = withScreen { screen ->
        for ((version, hmi, profile) in listOf(
            Triple("NBTevo_Z67890A", R.string.hmi_4, R.string.profile_id4),
            Triple("NBT_A12345Z", R.string.hmi_6, R.string.profile_conflict)
        )) {
            screen.review(version, hmi)
            screen.expect(profile)
            assertNull(screen.find(R.string.bench_open))
            assertNull(screen.find(R.string.audit_classic_zip))
            screen.tap(R.string.restart_profile)
        }
        assertNull(shadowOf(screen.activity).nextStartedActivity)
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
        fun review(version: String, hmi: Int) {
            tap(R.string.enter_version)
            texts(activity.window.decorView).filterIsInstance<EditText>().single().setText(version)
            tap(hmi)
            tap(R.string.review_profile)
        }

        fun carPlayToggle() = find(R.string.add_carplay) as CompoundButton

        fun expectBenchResults(selection: Int) {
            await(R.string.bench_again)
            expect(selection)
            expect(R.string.bench_success)
            expect(R.string.bench_normal)
            expect(R.string.bench_normal_ok)
            expect(R.string.bench_loss)
            expect(R.string.bench_loss_ok)
            expect(R.string.bench_corrupt)
            expect(R.string.bench_corrupt_ok)
            expect(R.string.bench_caveat)
            assertNull(find(R.string.bench_failure))
        }

        fun find(id: Int) = texts(activity.window.decorView)
            .firstOrNull { it.text.toString() == activity.getString(id) }

        fun expect(id: Int) {
            assertNotNull(activity.getString(id), find(id))
        }

        fun tap(id: Int) {
            val button = texts(activity.window.decorView).firstOrNull {
                it.isClickable && it.text.toString() == activity.getString(id)
            }
            requireNotNull(button) { activity.getString(id) }.performClick()
        }

        fun await(id: Int) {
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
