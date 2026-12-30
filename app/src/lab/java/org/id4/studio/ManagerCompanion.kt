// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.id4.studio.modules.ProjectionModule.Target
import java.security.MessageDigest

internal object ManagerCompanion {
    private const val PACKAGE = "org.nbtfoundry.manager"
    private const val PLAY = "https://play.google.com/store/apps/details?id=$PACKAGE"
    private const val PLAY_CERT = "2be1e6b31aa0a2cb00eef2617192f6671033f7a317b2f9b98d85a33dfef6f8d6"

    private sealed interface Destination {
        data object Play : Destination
        data object Blocked : Destination
        data class App(val launcher: ComponentName) : Destination
    }

    internal fun supports(target: Target): Boolean =
        target == Target.NBT_CLASSIC || target == Target.EVO_ID6

    fun show(activity: ProfileActivity, target: Target) {
        if (!supports(target) || !canLaunch(activity)) return

        val destination = resolveDestination(activity.packageManager)
        if (destination == Destination.Blocked) {
            reject(activity)
            return
        }
        val scope = if (target == Target.NBT_CLASSIC) R.string.manager_classic else R.string.manager_evo
        val action = if (destination == Destination.Play) R.string.manager_play else R.string.manager_open
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.manager_companion)
            .setMessage(activity.getString(scope) + "\n\n" + activity.getString(R.string.manager_notice))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(action) { _, _ ->
                if (!canLaunch(activity)) return@setPositiveButton
                if (destination != resolveDestination(activity.packageManager)) {
                    reject(activity)
                    return@setPositiveButton
                }
                val intent = when (destination) {
                    is Destination.App -> launcherIntent().setComponent(destination.launcher)
                    Destination.Play -> Intent(Intent.ACTION_VIEW, Uri.parse(PLAY))
                        .addCategory(Intent.CATEGORY_BROWSABLE)
                    Destination.Blocked -> return@setPositiveButton
                }
                try {
                    activity.startActivity(intent)
                } catch (_: RuntimeException) {
                    reject(activity)
                }
            }
            .show()
    }

    private fun canLaunch(activity: ProfileActivity): Boolean =
        !activity.isFinishing && !activity.isDestroyed &&
            activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private fun launcherIntent(): Intent = Intent(Intent.ACTION_MAIN)
        .setPackage(PACKAGE)
        .addCategory(Intent.CATEGORY_LAUNCHER)

    @Suppress("DEPRECATION")
    private fun resolveDestination(manager: PackageManager): Destination {
        try {
            val info = try {
                manager.getPackageInfo(PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
            } catch (_: PackageManager.NameNotFoundException) {
                return Destination.Play
            }
            if (info.packageName != PACKAGE || info.applicationInfo?.enabled != true) {
                return Destination.Blocked
            }
            val signer = info.signingInfo?.apkContentsSigners?.singleOrNull() ?: return Destination.Blocked
            if (!matchesPlayCertificate(signer.toByteArray())) return Destination.Blocked

            val launcher = manager.queryIntentActivities(launcherIntent(), 0).mapNotNull { resolution ->
                val activity = resolution.activityInfo ?: return@mapNotNull null
                if (activity.packageName != PACKAGE || !activity.enabled || !activity.exported
                    || activity.name.isNullOrBlank()) return@mapNotNull null
                ComponentName(PACKAGE, activity.name)
            }.distinct().singleOrNull() ?: return Destination.Blocked
            return Destination.App(launcher)
        } catch (_: RuntimeException) {
            return Destination.Blocked
        }
    }

    internal fun matchesPlayCertificate(certificate: ByteArray): Boolean {
        if (certificate.isEmpty()) return false
        val hash = MessageDigest.getInstance("SHA-256").digest(certificate)
        val expected = PLAY_CERT.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return MessageDigest.isEqual(expected, hash)
    }

    private fun reject(activity: ProfileActivity) {
        Toast.makeText(activity, R.string.manager_unavailable, Toast.LENGTH_LONG).show()
    }
}
