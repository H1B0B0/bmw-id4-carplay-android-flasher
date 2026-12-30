// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

internal abstract class StudioDiagnostics : StudioSurface() {
    protected abstract fun reviewObservation(report: ProfileReport)
    internal var diagnostics: Diagnostics? = null
    private val diagnosticWorker = Executors.newSingleThreadExecutor()
    private var running = false
    private var pendingReport: String? = null
    protected val diagnosticBusy get() = running || pendingReport != null

    private val saveReport = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { reply ->
        val text = pendingReport
        pendingReport = null
        if (reply.resultCode != RESULT_OK) return@registerForActivityResult
        val uri = reply.data?.data
        if (uri?.scheme != "content" || text == null) {
            home()
            label(R.string.export_interrupted)
        } else {
            runTask({
                requireNotNull(contentResolver.openOutputStream(uri, "wt")).use {
                    it.write(text.toByteArray(Charsets.UTF_8))
                }
            }) { outcome ->
                result.setText(if (outcome.isSuccess) R.string.saved else R.string.failed)
            }
        }
    }

    protected fun enet() {
        page(R.string.enet, R.string.enet_help)
        val link = button(R.string.link) {}
        val discover = button(R.string.find_gateway) {}
        val gateway = field(R.string.gateway)
        label(R.string.enet_consent)
        val identify = button(R.string.enet_start) {}
        val familyNote = label(R.string.family_only)
        var evidence: Evidence? = null
        val export = button(R.string.report) { evidence?.let(::exportReport) }
        val review = button(R.string.review_profile) {
            val observation = evidence ?: return@button
            reviewObservation(ProfileReport(observation.family, observation.observedVersion,
                requireNotNull(observation.reason)))
        }
        button(R.string.home) { home() }

        fun report(value: Evidence? = null) {
            evidence = value
            export.visibility = if (value == null) View.GONE else View.VISIBLE
            val knownFamily = value != null && value.family != EnetIdentity.Family.UNKNOWN
            review.visibility = if (knownFamily) View.VISIBLE else View.GONE
            familyNote.visibility = review.visibility
        }

        fun <T> step(failure: Int, read: (Diagnostics) -> T, success: (T) -> Unit) {
            if (busy) return
            report()
            gateway.isEnabled = false
            runTask({
                val reader = diagnostics ?: EthernetReader(
                    getSystemService(ConnectivityManager::class.java), Evidence())
                read(reader)
            }) { outcome ->
                gateway.isEnabled = true
                outcome.onSuccess(success).onFailure { error ->
                    val linkIssue = error as? LinkIssue
                    report(Evidence().apply {
                        reason = when (linkIssue?.reason) {
                            R.string.no_adapter -> Evidence.Reason.NO_ADAPTER
                            R.string.no_ip -> Evidence.Reason.NO_IPV4
                            null -> if (failure == R.string.bad_link) Evidence.Reason.ROUTE
                                else Evidence.Reason.ENET_UNKNOWN
                            else -> Evidence.Reason.ROUTE
                        }
                        if (linkIssue != null) {
                            ethernet = linkIssue.reason != R.string.no_adapter
                            route = false
                        }
                    })
                    result.setText(linkIssue?.reason ?: failure)
                }
            }
        }

        report()
        gateway.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable?) {
                if (evidence != null) {
                    report()
                    result.setText(R.string.idle)
                }
            }
        })
        link.setOnClickListener {
            step(R.string.bad_link, Diagnostics::checkLocalLink) { result.setText(R.string.route) }
        }
        discover.setOnClickListener {
            if (busy) return@setOnClickListener
            MaterialAlertDialogBuilder(this).setTitle(R.string.find_gateway)
                .setMessage(R.string.discovery_consent)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.ask_once) { _, _ ->
                    if (!busy) {
                        gateway.text?.clear()
                        step(R.string.no_answer, { reader ->
                            reader.discover().also { EnetIdentity.gateway(it) }
                        }) { suggested ->
                            gateway.setText(suggested)
                            result.setText(R.string.suggested)
                        }
                    }
                }.show()
        }
        identify.setOnClickListener {
            if (busy) return@setOnClickListener
            val target = gateway.text.toString().trim()
            if (runCatching { EnetIdentity.gateway(target) }.isFailure) {
                result.setText(R.string.no_gateway)
                report(Evidence().apply { reason = Evidence.Reason.ENET_UNKNOWN })
                return@setOnClickListener
            }
            step(R.string.unknown, { it.identify(target) }) { identity ->
                val value = Evidence().apply {
                    ethernet = true
                    route = true
                    family = identity.family
                    version = identity.firmware
                    reason = when (family) {
                        EnetIdentity.Family.CLASSIC -> Evidence.Reason.CLASSIC
                        EnetIdentity.Family.EVO -> Evidence.Reason.EVO_UNCONFIRMED
                        EnetIdentity.Family.UNKNOWN -> Evidence.Reason.ENET_UNKNOWN
                    }
                }
                report(value)
                result.text = when (identity.family) {
                    EnetIdentity.Family.CLASSIC -> getString(R.string.report_classic)
                    EnetIdentity.Family.EVO -> getString(R.string.evo,
                        value.observedVersion ?: getString(R.string.unread))
                    EnetIdentity.Family.UNKNOWN -> getString(R.string.unknown)
                }
            }
        }
    }

    private fun exportReport(evidence: Evidence) {
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val data = evidence.json(version, Build.VERSION.SDK_INT,
            resources.configuration.locales[0].language == "fr")
        MaterialAlertDialogBuilder(this).setTitle(R.string.report)
            .setMessage(getString(R.string.warning) + "\n\n" + data)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                if (!busy) {
                    pendingReport = data
                    try {
                        saveReport.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "application/json"
                            putExtra(Intent.EXTRA_TITLE, "id4-compatibility.json")
                            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                        })
                    } catch (_: ActivityNotFoundException) {
                        pendingReport = null
                        result.setText(R.string.failed)
                    }
                }
            }.show()
    }

    private fun <T> runTask(task: () -> T, show: (Result<T>) -> Unit) {
        running = true
        result.setText(R.string.waiting)
        diagnosticWorker.execute {
            val outcome = runCatching(task)
            runOnUiThread {
                running = false
                if (!isDestroyed && !isFinishing) show(outcome)
            }
        }
    }

    override fun onDestroy() {
        pendingReport = null
        diagnosticWorker.shutdownNow()
        super.onDestroy()
    }
}
