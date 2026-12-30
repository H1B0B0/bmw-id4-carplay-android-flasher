// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.TextView
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContentScreenTest {
    @Test fun classicMissingZipRoutesToTheVaultWithoutAPrepareAction() = withScreen { screen ->
        screen.reviewProfile("NBT_L15325B")
        screen.tap(R.string.prepared_open)
        screen.awaitText(screen.getString(R.string.prepared_missing))
        assertNull(screen.action(R.string.prepared_create))
        assertNull(screen.action(R.string.prepared_remove))
        screen.tap(R.string.vault_open)
        screen.awaitAction(R.string.vault_import)
    }

    @Test fun evoPreparedSelectionRequiresConfirmationForRemoval() = withScreen { screen ->
        screen.reviewProfile("NBTevo_E15413A", R.string.hmi_4)
        screen.tap(R.string.prepared_open)
        screen.awaitText(screen.getString(R.string.prepared_empty))
        screen.tap(R.string.prepared_create)
        screen.awaitAction(R.string.prepared_remove)
        val report = requireNotNull(LocalPreparation.run(
            screen.applicationContext, ProfileCatalog.EARLY_EVO, LocalPreparation.Action.READ
        ).report)
        screen.awaitText(screen.getString(R.string.prepared_verified, 13, 3_186_309L, report.sha256))
        assertNull(screen.action(R.string.prepared_create))
        screen.tap(R.string.prepared_remove)
        val dialog = requireNotNull(ShadowDialog.getLatestDialog())
        assertTrue(dialog.isShowing)
        dialog.cancel()
        shadowOf(Looper.getMainLooper()).idle()
        screen.tap(R.string.profile_result)
        screen.tap(R.string.prepared_open)
        screen.awaitText(screen.getString(R.string.prepared_verified, 13, 3_186_309L, report.sha256))
        screen.tap(R.string.prepared_remove)
        val confirm = requireNotNull(ShadowDialog.getLatestDialog())
        val positive = confirm.findViewById<TextView>(android.R.id.button1)
        assertEquals(screen.getString(R.string.prepared_remove_yes), positive.text.toString())
        assertTrue(positive.performClick())
        screen.awaitText(screen.getString(R.string.prepared_empty))
        assertNull(screen.action(R.string.prepared_remove))
    }

    @Test fun evoTrialUsesTheCurrentCarPlaySelection() = withScreen { screen ->
        screen.reviewProfile("NBTevo_E15413A", R.string.hmi_4)
        screen.tap(R.string.review_inventory)
        screen.awaitText(screen.getString(R.string.audit_ok, 26))

        assertFalse(screen.carPlayToggle().isChecked)
        screen.tap(R.string.component_trial)
        val androidAuto = screen.awaitTrial(files = 9, bytes = 1_392_804L, elf = 2, architecture = "ARM")
        assertFalse(screen.carPlayToggle().isChecked)
        screen.awaitAction(R.string.plan_detail)

        screen.carPlayToggle().performClick()
        assertTrue(screen.carPlayToggle().isChecked)
        screen.tap(R.string.component_trial)
        val combined = screen.awaitTrial(files = 16, bytes = 3_186_336L, elf = 4, architecture = "ARM")
        assertTrue(screen.carPlayToggle().isChecked)
        screen.awaitAction(R.string.plan_detail)
        assertFalse("The combined selection reported the Android Auto-only digest", combined == androidAuto)
    }

    @Test fun classicTrialIsUnavailableWithoutAVerifiedPackage() = withScreen { screen ->
        screen.openClassicVault()
        screen.awaitAction(R.string.vault_import)
        assertNull(screen.action(R.string.component_trial))
    }

    @Test fun classicTrialReadsTheImportedReferencePackage() {
        val path = System.getenv("NBT_CLASSIC_ZIP")
        assumeTrue("Set NBT_CLASSIC_ZIP to the valinet v154 archive", !path.isNullOrBlank())
        val archive = File(requireNotNull(path))
        assertTrue("NBT_CLASSIC_ZIP must refer to a local archive", archive.isFile)

        withScreen { screen ->
            screen.openClassicVault()
            val uri = archive.inputStream().use { pickerFixture(screen, "classic-v154.zip", it) }
            screen.tap(R.string.vault_import)
            val activity = shadowOf(screen)
            val picker = activity.nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.action)
            assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
            activity.receiveResult(picker, Activity.RESULT_OK, Intent().setData(uri))
            screen.awaitText(screen.getString(R.string.vault_ready))

            screen.tap(R.string.component_trial)
            screen.awaitTrial(files = 8, bytes = 8_570_832L, elf = 4, architecture = "x86")
            screen.awaitAction(R.string.vault_import)
        }
    }

    private fun withScreen(test: (ProfileActivity) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            test(controller.get())
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun ProfileActivity.reviewProfile(version: String, hmi: Int? = null) {
        tap(R.string.enter_version)
        texts(window.decorView).filterIsInstance<EditText>().single().setText(version)
        if (hmi != null) {
            val option = awaitAction(hmi) as CompoundButton
            option.performClick()
            assertTrue(option.isChecked)
        }
        tap(R.string.review_profile)
    }

    private fun ProfileActivity.openClassicVault() {
        reviewProfile("NBT_L15325B")
        awaitText(getString(R.string.profile_classic))
        tap(R.string.vault_open)
        awaitText(getString(R.string.vault_empty))
    }

    private fun ProfileActivity.awaitTrial(files: Int, bytes: Long, elf: Int, architecture: String): String {
        val marker = "<digest>"
        val expected = getString(R.string.component_pass, files, bytes, elf, architecture, marker)
        val (before, after) = expected.split(marker)
        val pattern = Regex(Regex.escape(before) + "([a-f0-9]{64})" + Regex.escape(after))
        val digest = await("trial result for $files files") {
            shownTexts().mapNotNull { pattern.find(it.text.toString())?.groupValues?.get(1) }.firstOrNull()
        }
        assertFalse("Result opened a dialog", ShadowDialog.getLatestDialog()?.isShowing ?: false)
        awaitAction(R.string.component_trial)
        return digest
    }

    private fun ProfileActivity.carPlayToggle() = awaitAction(R.string.add_carplay) as CompoundButton

    private fun ProfileActivity.tap(id: Int) {
        assertTrue("Click not handled: " + getString(id), awaitAction(id).performClick())
    }

    private fun ProfileActivity.action(id: Int) = shownTexts()
        .firstOrNull { it.isClickable && it.isEnabled && it.text.toString() == getString(id) }

    private fun ProfileActivity.awaitAction(id: Int) = await(getString(id)) { action(id) }

    private fun ProfileActivity.awaitText(expected: String) = await(expected) {
        shownTexts().firstOrNull { it.text.toString() == expected }
    }

    private fun <T : Any> await(description: String, find: () -> T?): T {
        repeat(1_000) {
            shadowOf(Looper.getMainLooper()).idle()
            find()?.let { return it }
            Thread.sleep(10)
        }
        throw AssertionError("Missing on screen: $description")
    }

    private fun ProfileActivity.shownTexts() = texts(window.decorView).filter { it.isShown }

    private fun texts(view: View): Sequence<TextView> = when (view) {
        is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
        is TextView -> sequenceOf(view)
        else -> emptySequence()
    }
}
