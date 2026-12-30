// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.ComponentName
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import org.id4.studio.modules.ProjectionModule.Target
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManagerCompanionTest {
    private val id = "org.nbtfoundry.manager"
    private val component = ComponentName(id, "$id.MainActivity")

    @Test fun onlyClassicAndId6OfferTheCompanion() {
        assertEquals(setOf(Target.NBT_CLASSIC, Target.EVO_ID6), Target.values()
            .filter(ManagerCompanion::supports).toSet())
    }

    @Test fun missingCompanionOpensOnlyTheOfficialListingAfterConfirmation() = withActivity { activity ->
        ManagerCompanion.show(activity, Target.NBT_CLASSIC)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(activity.getString(R.string.manager_play),
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).text.toString())
        assertNull(shadowOf(activity).nextStartedActivity)
        confirm(dialog)
        val intent = requireNotNull(shadowOf(activity).nextStartedActivity)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://play.google.com/store/apps/details?id=org.nbtfoundry.manager", intent.dataString)
        assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
        assertNull(intent.extras)
        assertNull(intent.clipData)
    }

    @Test fun cancellingTheDialogOpensNothing() = withActivity { activity ->
        ManagerCompanion.show(activity, Target.EVO_ID6)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test fun installedAppWithDifferentSignatureIsRejected() = withActivity { activity ->
        installPackage(activity, byteArrayOf(1, 2, 3))
        ManagerCompanion.show(activity, Target.EVO_ID6)
        assertEquals(activity.getString(R.string.manager_unavailable), ShadowToast.getTextOfLatestToast())
        assertNull(shadowOf(activity).nextStartedActivity)
        assertFalse(ManagerCompanion.matchesPlayCertificate(byteArrayOf()))
        assertFalse(ManagerCompanion.matchesPlayCertificate(byteArrayOf(1, 2, 3)))
    }

    @Test fun confirmationRechecksWhetherTheCompanionIsInstalled() = withActivity { activity ->
        ManagerCompanion.show(activity, Target.NBT_CLASSIC)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        installPackage(activity, byteArrayOf(1, 2, 3))
        confirm(dialog)
        assertNull(shadowOf(activity).nextStartedActivity)
        assertEquals(activity.getString(R.string.manager_unavailable), ShadowToast.getTextOfLatestToast())
    }

    @Test fun matchingPlayCertificateOpensExplicitLauncherWithoutData() {
        val path = System.getenv("NBT_PLAY_CERT_DER")?.takeIf { it.isNotBlank() } ?: return
        val certificate = File(path).readBytes()
        assertTrue("The supplied certificate must match the pinned public Play fingerprint",
            ManagerCompanion.matchesPlayCertificate(certificate))
        withActivity { activity ->
            installPackage(activity, certificate)
            ManagerCompanion.show(activity, Target.EVO_ID6)
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertEquals(activity.getString(R.string.manager_open),
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).text.toString())
            assertNull(shadowOf(activity).nextStartedActivity)
            confirm(dialog)
            val intent = requireNotNull(shadowOf(activity).nextStartedActivity)
            assertEquals(Intent.ACTION_MAIN, intent.action)
            assertEquals(component, intent.component)
            assertEquals(id, intent.`package`)
            assertEquals(setOf(Intent.CATEGORY_LAUNCHER), intent.categories)
            assertNull(intent.data)
            assertNull(intent.extras)
            assertNull(intent.clipData)
            assertEquals(0, intent.flags)
        }
    }

    private fun confirm(dialog: AlertDialog) {
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun installPackage(activity: ProfileActivity, certificate: ByteArray) {
        val manager = shadowOf(activity.packageManager)
        val application = ApplicationInfo().apply { packageName = id; enabled = true }
        val launcher = ActivityInfo().apply {
            packageName = id
            name = component.className
            enabled = true
            exported = true
            applicationInfo = application
        }
        manager.installPackage(PackageInfo().apply {
            packageName = id
            applicationInfo = application
            activities = arrayOf(launcher)
            signingInfo = ReflectionHelpers.callConstructor(SigningInfo::class.java).also {
                shadowOf(it).setSignatures(arrayOf(Signature(certificate)))
            }
        })
        val query = Intent(Intent.ACTION_MAIN).setPackage(id).addCategory(Intent.CATEGORY_LAUNCHER)
        manager.addResolveInfoForIntent(query, ResolveInfo().apply { activityInfo = launcher })
    }

    private fun withActivity(test: (ProfileActivity) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            test(controller.get())
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
