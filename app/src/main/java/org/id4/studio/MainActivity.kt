package org.id4.studio

import android.net.ConnectivityManager
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

import android.widget.TextView

class MainActivity : StudioSurface() {
    internal var diagnostics: Diagnostics? = null
    private var evidence = Evidence()
    private var pendingReport: String? = null
    private val saveReport = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = pendingReport
        pendingReport = null
        if (uri != null && text != null) perform(R.string.saved) {
            requireNotNull(contentResolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray()) }
        }
    }

    private fun export() {
        if (evidence.reason == null) return
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val data = evidence.json(version, android.os.Build.VERSION.SDK_INT,
            resources.configuration.locales[0].language == "fr")
        MaterialAlertDialogBuilder(this).setTitle(R.string.report)
            .setMessage(getString(R.string.warning) + "\n\n" + data)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                pendingReport = data
                saveReport.launch("id4-compatibility.json")
            }.show()
    }

    private fun reader() = diagnostics ?: EthernetReader(getSystemService(ConnectivityManager::class.java), evidence)
    private val worker = Executors.newSingleThreadExecutor()
    private var latest: Evidence? = null
    override val busy get() = active.get()
    companion object { private val active = java.util.concurrent.atomic.AtomicBoolean(false) }
    internal var moduleSource: (((java.io.InputStream) -> Unit) -> Unit)? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        home()
    }

    override fun home() {
        start(1)
        hero { enet() }
        label(R.string.locked,15f)
        choice(R.string.read,R.string.guide_detail,R.drawable.ic_shield) { guide() }
        choice(R.string.archive,R.string.module_detail,R.drawable.ic_archive) { modules() }
        val record = latest
        if (record != null) {
            choice(R.string.report,R.string.last_read,R.drawable.ic_save) {
                evidence = record
                export()
            }
        }
        status()
        result.visibility = View.GONE
    }

    private enum class Action { OPEN, PREPARE, REMOVE }

    override fun modules() { packageAction(Action.OPEN) }

    private fun packageAction(action: Action) {
        if (!active.compareAndSet(false,true)) return
        start(2)
        label(R.string.modules,28f)
        group {
            label(R.string.aa_name,21f)
            status()
            result.setText(if (action == Action.PREPARE) R.string.fetching else R.string.waiting)
            val bar = com.google.android.material.progressindicator.LinearProgressIndicator(this)
            bar.isIndeterminate = true
            (result.parent as android.view.ViewGroup).addView(bar)
        }
        worker.execute {
            val answer = runCatching {
                val store = ModuleAudit(applicationContext)
                when (action) {
                    Action.OPEN -> store.cached()
                    Action.PREPARE -> store.prepare(moduleSource ?: { consume ->
                        Updates.module(applicationContext,consume)
                    })
                    Action.REMOVE -> { store.forget(); null }
                }
            }
            runOnUiThread {
                active.set(false)
                if (isDestroyed || isFinishing) return@runOnUiThread
                val message = when {
                    answer.exceptionOrNull() is Updates.NoInternet -> R.string.no_internet
                    answer.isFailure && action == Action.OPEN -> R.string.invalid_saved
                    answer.isFailure && action == Action.REMOVE -> R.string.remove_failed
                    answer.isFailure -> R.string.package_error
                    action == Action.REMOVE -> R.string.removed
                    else -> R.string.unchecked
                }
                catalog(answer.getOrNull(),message)
            }
        }
    }

    private fun catalog(report: ModuleAudit.Report?, message: Int) {
        start(2)
        label(R.string.modules,28f)
        val prefs = getSharedPreferences("projection",MODE_PRIVATE)
        val carPlay = prefs.getBoolean("carPlay",false)
        group {
            label(R.string.aa_name,22f)
            label(R.string.source,14f)
            status()
            if (report == null) {
                result.setText(message)
                button(R.string.prepare_phone) { packageAction(Action.PREPARE) }
                label(R.string.download_info,14f)
            } else {
                result.text = getString(R.string.audit_ok,report.files)
                val summary = label(R.string.selection,16f)
                fun refresh(selected: Boolean) {
                    val plan = report.plan(selected)
                    summary.text = getString(R.string.selection,
                        getString(if (selected) R.string.pair else R.string.aa_name), plan.size,
                        plan.sumOf { it.size })
                }
                refresh(carPlay)
                toggle(R.string.add_carplay,carPlay) { selected ->
                    prefs.edit().putBoolean("carPlay",selected).apply()
                    refresh(selected)
                }
                label(R.string.plan_help,14f)
                button(R.string.plan_detail) {
                    val entries = report.plan(prefs.getBoolean("carPlay",false))
                    val text = entries.joinToString("\n") { it.path } + "\n\nSHA-256 · ZIP\n" + report.sha
                    MaterialAlertDialogBuilder(this).setTitle(R.string.plan_detail).setMessage(text)
                        .setPositiveButton(android.R.string.ok,null).show()
                }
            }
        }
        group {
            label(R.string.required,20f)
            label(R.string.hold,15f)
            button(R.string.enet) { enet() }
        }
        group {
            label(R.string.credit_line,14f)
            button(R.string.terms) {
                val names = arrayOf("NOTICE.md","LICENSE.md","LICENSE-GPL-3.0.txt",
                    "GPL-PERMISSIONS.md","THIRD-PARTY-LICENSES.txt")
                MaterialAlertDialogBuilder(this).setTitle(R.string.terms).setItems(names) { _, i ->
                    val text = assets.open(names[i]).bufferedReader().use { it.readText() }
                    MaterialAlertDialogBuilder(this).setTitle(names[i]).setMessage(text)
                        .setPositiveButton(android.R.string.ok,null).show()
                }.show()
            }
            if (report != null) button(R.string.forget) {
                MaterialAlertDialogBuilder(this).setMessage(R.string.forget_detail)
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(R.string.forget) { _, _ -> packageAction(Action.REMOVE) }.show()
            }
        }
    }

    override fun about() {
        start(3)
        label(R.string.info,28f)
        group {
            label(R.string.title,21f)
            label(R.string.lab_channel,15f).apply {
                val name = packageManager.getPackageInfo(packageName,0).versionName.orEmpty()
                text = name + if (packageName.endsWith(".lab")) "\n" + text else ""
            }
            label(R.string.credits,15f)
            button(R.string.releases) {
                try {
                    startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(Updates.SITE)))
                } catch (_: Exception) { result.setText(R.string.no_browser) }
            }
        }
        status()
        if (packageName.endsWith(".lab")) return
        label(R.string.updates,21f)
        label(R.string.privacy, 14f)
        val status = label(R.string.optional)
        button(R.string.check) {
            updateTask(status, { Updates.query(this) }) { offer ->
                if (offer == null) status.setText(R.string.current)
                else {
                    status.text = getString(R.string.available, offer.tag)
                    MaterialAlertDialogBuilder(this).setTitle(status.text)
                        .setMessage(R.string.download).setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            updateTask(status, { Updates.download(this, offer) }) { file ->
                                status.setText(R.string.checked)
                                MaterialAlertDialogBuilder(this).setMessage(R.string.install_update)
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .setPositiveButton(android.R.string.ok) { _, _ ->
                                        if (!busy) try {
                                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                                this, packageName + ".updates", file)
                                            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW)
                                                .setDataAndType(uri, "application/vnd.android.package-archive")
                                                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                        } catch (_: Exception) { status.setText(R.string.offline) }
                                    }.show()
                            }
                        }.show()
                }
            }
        }
    }

    private fun <T> updateTask(status: TextView, work: () -> T, display: (T) -> Unit) {
        if (!active.compareAndSet(false, true)) return
        status.setText(R.string.waiting)
        worker.execute {
            val answer = runCatching(work)
            runOnUiThread {
                active.set(false)
                if (!isDestroyed && !isFinishing && lifecycle.currentState.isAtLeast(
                        androidx.lifecycle.Lifecycle.State.RESUMED)) {
                    answer.onSuccess(display).onFailure { status.setText(R.string.offline) }
                } else if (!isDestroyed) status.setText(R.string.optional)
            }
        }
    }

    private fun perform(success: Int, task: () -> Unit) {
        if (busy) return
        if (!active.compareAndSet(false, true)) return
        result.visibility = View.VISIBLE
        result.setText(R.string.waiting)
        worker.execute {
            val status = try { task(); getString(success) }
            catch (e: Probe.Unapproved) { getString(R.string.unsupported, e.firmware) }
            catch (_: Exception) { getString(R.string.failed) }
            runOnUiThread {
                active.set(false)
                if (!isDestroyed) {
                    result.text = status
                    result.requestRectangleOnScreen(android.graphics.Rect(0,0,result.width,result.height))
                }
            }
        }
    }

    private fun enet() {
        evidence = Evidence()
        page(R.string.enet, R.string.enet_help)
        button(R.string.link) {
            step(R.string.bad_link, { reader().checkLocalLink() }) { result.setText(R.string.route) }
        }
        val discover = button(R.string.find_gateway) {}
        val ip = field(R.string.gateway)
        discover.setOnClickListener {
            if (busy) return@setOnClickListener
            MaterialAlertDialogBuilder(this).setTitle(R.string.find_gateway)
                .setMessage(R.string.discovery_consent)
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.ask_once) { _, _ ->
                    ip.text?.clear()
                    evidence = Evidence()
                    var suggested = ""
                    step(R.string.no_answer, { suggested = reader().discover() }) {
                        ip.setText(suggested)
                        result.setText(R.string.suggested)
                    }
                }.show()
        }
        label(R.string.enet_consent)
        button(R.string.enet_start) {
            val target = ip.text.toString().trim()
            if (runCatching { EnetIdentity.gateway(target) }.isFailure) {
                result.setText(R.string.no_gateway)
                evidence.reason = Evidence.Reason.ENET_UNKNOWN
                offerExport()
            } else {
                evidence = Evidence()
                var identity: EnetIdentity? = null
                step(R.string.unknown, { identity = reader().identify(target) }) {
                    val id = requireNotNull(identity)
                    evidence.family = id.family
                    evidence.version = id.firmware
                    evidence.reason = when (id.family) {
                        EnetIdentity.Family.CLASSIC -> Evidence.Reason.CLASSIC
                        EnetIdentity.Family.EVO -> Evidence.Reason.EVO_UNCONFIRMED
                        else -> Evidence.Reason.ENET_UNKNOWN
                    }
                    page(R.string.enet, R.string.family_only)
                    offerExport()
                    result.text = when (id.family) {
                        EnetIdentity.Family.CLASSIC -> getString(R.string.classic)
                        EnetIdentity.Family.EVO -> getString(R.string.evo, id.firmware ?: getString(R.string.unread))
                        else -> getString(R.string.unknown)
                    }
                    if (id.family == EnetIdentity.Family.EVO) button(R.string.read) { guide() }
                    button(R.string.home) { home() }
                }
            }
        }
        button(R.string.home) { home() }
    }

    private fun guide() {
        evidence = Evidence()
        page(R.string.prepare, R.string.check_model)
        button(R.string.confirm_model) {
            page(R.string.cable, R.string.plug)
            button(R.string.link) {
                step(R.string.bad_link, { reader().checkLocalLink() }) { access() }
            }
            button(R.string.home) { home() }
        }
        button(R.string.home) { home() }
    }

    private fun access() {
        page(R.string.access, R.string.temporary)
        result.setText(R.string.route)
        button(R.string.learn) {
            MaterialAlertDialogBuilder(this).setTitle(R.string.learn)
                .setMessage(R.string.external)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.browser) { _, _ ->
                    result.setText(R.string.returned)
                    try {
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://ssh.bavarian-aa.uk/"))
                        intent.addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                        intent.selector = android.content.Intent(android.content.Intent.ACTION_MAIN)
                            .addCategory(android.content.Intent.CATEGORY_APP_BROWSER)
                        startActivity(intent)
                    } catch (_: Exception) { result.setText(R.string.no_browser) }
                }.show()
        }
        label(R.string.permission)
        button(R.string.authorized) {
            step(R.string.no_ssh, { reader().available() }) { credentials() }
        }
        button(R.string.home) { home() }
    }

    private fun credentials() {
        page(R.string.identity, R.string.verify_host)
        result.setText(R.string.greeting)
        val pin = field(R.string.pin)
        val password = field(R.string.password, true)
        button(R.string.inspect) {
            val fingerprint = pin.text.toString().trim()
            if (!Probe.accepts(fingerprint, fingerprint) || password.text.isNullOrEmpty()) {
                password.text?.clear()
                result.setText(R.string.missing)
            } else {
                evidence = Evidence().apply { greeting = true }
                val bytes = password.text.toString().toByteArray()
                password.text?.clear()
                step(R.string.read_failed, {
                    try { reader().inspect(fingerprint, bytes) }
                    finally { bytes.fill(0) }
                }) { finishGuide(getString(R.string.detected)) }
            }
        }
        button(R.string.home) { password.text?.clear(); home() }
    }

    private fun step(failure: Int, work: () -> Unit, next: () -> Unit) {
        if (!active.compareAndSet(false, true)) return
        result.setText(R.string.waiting)
        worker.execute {
            val outcome = runCatching(work)
            runOnUiThread {
                active.set(false)
                if (isDestroyed || isFinishing) return@runOnUiThread
                val error = outcome.exceptionOrNull()
                if (error is LinkIssue) {
                    evidence.route = false
                    evidence.ethernet = error.reason != R.string.no_adapter
                    evidence.reason = when (error.reason) {
                        R.string.no_ip -> Evidence.Reason.NO_IPV4
                        R.string.no_adapter -> Evidence.Reason.NO_ADAPTER
                        else -> Evidence.Reason.ROUTE
                    }
                } else if (error != null) {
                    evidence.reason = when {
                        error is Probe.Unapproved -> Evidence.Reason.FIRMWARE_UNAPPROVED
                        failure == R.string.no_ssh -> Evidence.Reason.SSH_UNAVAILABLE
                        failure == R.string.unknown || failure == R.string.no_answer -> Evidence.Reason.ENET_UNKNOWN
                        else -> Evidence.Reason.SSH_INCOMPLETE
                    }
                } else {
                    evidence.ethernet = true
                    evidence.route = true
                    if (failure == R.string.no_ssh) evidence.greeting = true
                    if (failure == R.string.read_failed) evidence.reason = Evidence.Reason.HARDWARE_UNPROVEN
                }
                if (error != null && error !is Probe.Unapproved) offerExport()
                when {
                    error is LinkIssue -> result.setText(error.reason)
                    error is Probe.Unapproved -> finishGuide(getString(R.string.unsupported, error.firmware))
                    error != null -> result.setText(failure)
                    else -> next()
                }
            }
        }
    }

    private fun finishGuide(message: String) {
        page(R.string.finished, R.string.closed)
        result.text = message
        offerExport()
        button(R.string.archive) { modules() }
        button(R.string.home) { home() }
    }

    private fun offerExport() {
        latest = evidence
        if (body.findViewWithTag<View>("export") == null)
            button(R.string.report) { export() }.tag = "export"
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
