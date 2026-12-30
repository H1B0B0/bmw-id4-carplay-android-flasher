package org.id4.studio

import android.net.ConnectivityManager
import android.os.Bundle
import android.text.InputType
import android.view.WindowManager
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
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
    private val demo = Demo()
    private val lab by lazy { PhoneLab(applicationContext) }
    private fun recoveryPending() = demo.pending() || lab.blocked()
    private lateinit var body: LinearLayout
    private lateinit var result: TextView
    private val busy get() = active.get()
    companion object { private val active = java.util.concurrent.atomic.AtomicBoolean(false) }
    private val choose = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) labTask {
            requireNotNull(contentResolver.openInputStream(uri)).use { lab.prepare(it) }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (resources.displayMetrics.density * 22).toInt()
            setPadding(pad, pad, pad, pad)
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(body)
        })
        home()
    }

    private fun label(id: Int, size: Float = 16f) = TextView(this).apply {
        setText(id)
        textSize = size
        setPadding(0, 20, 0, 20)
        body.addView(this)
    }

    private fun button(id: Int, click: () -> Unit) = MaterialButton(this).apply {
        setText(id)
        setOnClickListener { if (!busy) click() }
        body.addView(this)
    }

    private fun field(title: Int, secret: Boolean = false) = TextInputEditText(this).apply {
        setHint(title)
        isSaveEnabled = false
        importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        inputType = InputType.TYPE_CLASS_TEXT or
            (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        body.addView(this)
    }

    private fun home() {
        body.removeAllViews()
        label(R.string.title, 30f)
        label(R.string.locked)
        button(R.string.enet) { enet() }
        button(R.string.read) { guide() }
        button(R.string.demo) { simulation() }
        label(R.string.lab, 14f)
        label(R.string.archive, 21f)
        label(R.string.source)
        labMenu()
        result = label(R.string.idle)
        result.accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        label(R.string.updates, 21f)
        if (packageName.endsWith(".lab")) {
            label(R.string.lab_channel)
            return
        }
        label(R.string.privacy, 14f)
        val status = label(R.string.optional)
        button(R.string.check) {
            if (recoveryPending()) status.setText(R.string.pending_update)
            else updateTask(status, { Updates.query(this) }) { offer ->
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
                                        if (!busy && !recoveryPending()) try {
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
        button(R.string.releases) {
            try {
                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(Updates.SITE)))
            } catch (_: Exception) { status.setText(R.string.offline) }
        }
    }

    private fun <T> updateTask(status: TextView, work: () -> T, display: (T) -> Unit) {
        if (recoveryPending() || !active.compareAndSet(false, true)) return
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

    private fun page(title: Int, text: Int) {
        body.removeAllViews()
        (body.parent as ScrollView).scrollTo(0, 0)
        label(title, 25f)
        label(text)
        result = label(R.string.idle)
        result.accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    private fun enet() {
        evidence = Evidence()
        page(R.string.enet, R.string.enet_help)
        button(R.string.link) {
            step(R.string.bad_link, { reader().checkLocalLink() }) { result.setText(R.string.route) }
        }
        val ip = field(R.string.gateway)
        label(R.string.enet_consent)
        button(R.string.enet_start) {
            val target = ip.text.toString().trim()
            if (runCatching { EnetIdentity.gateway(target) }.isFailure) {
                result.setText(R.string.no_gateway)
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
                    button(R.string.report) { export() }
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
                        failure == R.string.unknown -> Evidence.Reason.ENET_UNKNOWN
                        else -> Evidence.Reason.SSH_INCOMPLETE
                    }
                } else {
                    evidence.ethernet = true
                    evidence.route = true
                    if (failure == R.string.no_ssh) evidence.greeting = true
                    if (failure == R.string.read_failed) evidence.reason = Evidence.Reason.HARDWARE_UNPROVEN
                }
                if (error != null && error !is Probe.Unapproved &&
                    body.findViewWithTag<View>("export") == null)
                    button(R.string.report) { export() }.tag = "export"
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
        button(R.string.report) { export() }
        label(R.string.source)
        labMenu()
        button(R.string.home) { home() }
    }

    private fun labMenu() {
        button(R.string.choose) { choose.launch(arrayOf("*/*")) }
        if (lab.exists()) button(R.string.resume_lab) { labTask { lab.open() } }
    }

    private fun labTask(task: () -> PhoneLab.State) {
        if (!active.compareAndSet(false, true)) return
        result.setText(R.string.waiting)
        worker.execute {
            val state = runCatching(task).getOrNull()
            runOnUiThread {
                active.set(false)
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (state == null) result.setText(R.string.package_error) else plan(state)
            }
        }
    }

    private fun plan(state: PhoneLab.State) {
        page(R.string.plan, R.string.plan_detail)
        result.setText(when {
            state.pending -> R.string.interrupted
            state.active == 3 -> R.string.installed
            else -> R.string.empty
        })
        fun action(label: Int, operation: PhoneLab.Action) {
            button(label) {
                MaterialAlertDialogBuilder(this).setTitle(label).setMessage(R.string.phone_only)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        labTask { lab.apply(operation, true) }
                    }.show()
            }
        }
        if (state.pending) action(R.string.recover, PhoneLab.Action.RECOVER)
        else {
            if (state.active == 0) {
                action(R.string.install, PhoneLab.Action.INSTALL)
                action(R.string.drop, PhoneLab.Action.INTERRUPT)
            } else action(R.string.remove, PhoneLab.Action.REMOVE)
            if (state.backup != -1) action(R.string.restore, PhoneLab.Action.RESTORE)
        }
        button(R.string.home) { home() }
    }

    private fun simulation() {
        body.removeAllViews()
        label(R.string.demo, 28f)
        label(R.string.synthetic)
        label(when {
            demo.pending() -> R.string.interrupted
            demo.installed() -> R.string.installed
            else -> R.string.empty
        }, 20f)
        fun action(id: Int, op: Demo.Action, fault: Demo.Fault = Demo.Fault.NONE) {
            button(id) {
                MaterialAlertDialogBuilder(this).setTitle(id).setMessage(R.string.confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        try { demo.apply(op, true, fault) }
                        catch (_: java.io.IOException) { /* render current disk state */ }
                        simulation()
                    }.show()
            }
        }
        if (demo.pending()) action(R.string.recover, Demo.Action.RECOVER)
        else {
            if (demo.installed()) action(R.string.remove, Demo.Action.REMOVE)
            else {
                action(R.string.install, Demo.Action.INSTALL)
                action(R.string.drop, Demo.Action.INSTALL, Demo.Fault.DROP_FIRST)
            }
            if (demo.hasBackup()) action(R.string.restore, Demo.Action.RESTORE)
        }
        button(R.string.home) { home() }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
