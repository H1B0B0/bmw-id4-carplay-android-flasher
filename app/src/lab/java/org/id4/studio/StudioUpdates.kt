// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Intent
import android.net.Uri
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.concurrent.Executors

internal class StudioUpdates(private val activity: ProfileActivity) {
    private val worker = Executors.newSingleThreadExecutor()
    private var dialog: AlertDialog? = null
    private var closed = false
    private var running = false
    val busy get() = running

    fun render() {
        val installed = activity.packageManager.getPackageInfo(activity.packageName, 0)
        val name = installed.versionName.orEmpty()
        val channel = Updates.channel(activity.packageName, activity.applicationInfo.flags,
            name, installed.longVersionCode)
        activity.updateLabel(R.string.lab_channel, 15f).apply {
            text = if (channel == Updates.Channel.LAB) name else "$name\n$text"
        }
        if (channel != Updates.Channel.LAB) return

        activity.updateLabel(R.string.updates, 21f)
        activity.updateLabel(R.string.lab_privacy, 14f)
        val status = activity.updateLabel(R.string.optional)
        activity.updateButton(R.string.check) {
            runTask(status, { Updates.query(activity.applicationContext) }) { offer ->
                if (offer == null) status.setText(R.string.current)
                else confirmDownload(status, offer)
            }
        }
        activity.updateButton(R.string.releases) {
            try {
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Updates.SITE)))
            } catch (_: Exception) {
                status.setText(R.string.no_browser)
            }
        }
    }

    private fun confirmDownload(status: TextView, offer: Updates.Offer) {
        status.text = activity.getString(R.string.available, offer.tag)
        dialog = MaterialAlertDialogBuilder(activity).setTitle(status.text)
            .setMessage(R.string.download)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                runTask(status, { Updates.download(activity.applicationContext, offer) },
                    discard = { it.delete() }) { confirmInstall(status, it) }
            }.show()
    }

    private fun confirmInstall(status: TextView, file: File) {
        status.setText(R.string.checked)
        var handedOff = false
        dialog = MaterialAlertDialogBuilder(activity).setMessage(R.string.install_update)
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener { if (!handedOff) file.delete() }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (canDisplay(status)) {
                    try {
                        val uri = FileProvider.getUriForFile(activity, activity.packageName + ".updates", file)
                        activity.startActivity(Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        handedOff = true
                    } catch (_: Exception) {
                        status.setText(R.string.offline)
                    }
                }
            }.show()
    }

    private fun canDisplay(status: TextView) =
        !closed && !activity.isDestroyed && !activity.isFinishing && status.isAttachedToWindow &&
            activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private fun <T> runTask(
        status: TextView,
        work: () -> T,
        discard: (T) -> Unit = {},
        display: (T) -> Unit
    ) {
        if (busy || !canDisplay(status)) return
        running = true
        status.setText(R.string.waiting)
        worker.execute {
            val result = runCatching(work)
            activity.runOnUiThread {
                running = false
                if (canDisplay(status)) {
                    result.onSuccess(display).onFailure { status.setText(R.string.offline) }
                } else {
                    result.onSuccess(discard)
                    if (!closed && status.isAttachedToWindow) status.setText(R.string.optional)
                }
            }
        }
    }

    fun close() {
        closed = true
        dialog?.dismiss()
        dialog = null
        worker.shutdownNow()
    }
}
