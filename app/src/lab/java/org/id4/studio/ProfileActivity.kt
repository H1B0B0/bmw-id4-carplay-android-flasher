// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Intent
import android.net.ConnectivityManager
import android.os.Bundle
import android.widget.RadioButton
import android.widget.RadioGroup
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.radiobutton.MaterialRadioButton
import org.id4.studio.modules.ClassicBench
import org.id4.studio.modules.ClassicBench.Scenario
import org.id4.studio.modules.ProjectionModule
import org.id4.studio.modules.ProjectionModule.Support
import java.util.concurrent.Executors

/** Lab launcher. Only a declared profile survives navigation, never the entered text or file. */
internal class ProfileActivity : StudioPackages() {
    private val worker = Executors.newSingleThreadExecutor()
    private val updates = StudioUpdates(this)
    private var reading = false
    override val busy get() = reading || diagnosticBusy || updates.busy
    private var current: HeadProfile? = null
    private var imported = false
    private var fromReport = false
    private var evidence: PublishedEvidence.Match? = null
    override val currentRoute get() = current?.let(ProfileCatalog::forProfile)

    private val zipPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { reply ->
        if (reply.resultCode != RESULT_OK || current != HeadProfile.NBT_CLASSIC) return@registerForActivityResult
        val archive = checkNotNull(ProfileCatalog.NBT.localArchive)
        val uri = reply.data?.data
        start()
        label(R.string.profile_classic, 24f)
        status()
        result.setText(R.string.waiting)
        readLocal({
            require(uri != null && uri.scheme == "content")
            readDocument(uri) { archive.matches(it) }
        }) { matched ->
            result.setText(when (matched) {
                true -> R.string.audit_match
                false -> R.string.audit_mismatch
                null -> R.string.audit_unreadable
            })
            label(R.string.audit_notice)
            label(R.string.lab_lock)
            button(R.string.profile_result) { modules() }
        }
    }

    private fun localDocument(mime: String) = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = mime
        putExtra(Intent.EXTRA_LOCAL_ONLY, true)
    }

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { reply ->
        if (reply.resultCode != RESULT_OK) return@registerForActivityResult
        reset()
        val uri = reply.data?.data
        if (uri == null || uri.scheme != "content") {
            home()
            label(R.string.report_invalid)
            return@registerForActivityResult
        }
        start()
        label(R.string.reading_report, 20f)
        readLocal({
            readDocument(uri) { ProfileReport.read(it) }
        }) { report ->
            if (report != null) identify(report) else {
                home()
                label(R.string.report_invalid)
            }
        }
    }

    override fun <T> readLocal(read: () -> T, done: (T?) -> Unit) {
        reading = true
        worker.execute {
            val data = try { read() } catch (_: Exception) { null }
            runOnUiThread {
                reading = false
                if (!isFinishing && !isDestroyed) done(data)
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        home()
    }

    private fun reset() {
        evidence = null
        current = null
        imported = false
        fromReport = false
    }

    override fun home() {
        releaseEthernet()
        start(1)
        current?.let { profile ->
            group {
                label(R.string.profile_session, 14f)
                label(ProfileCatalog.forProfile(profile).title, 21f)
                button(R.string.profile_result) { modules() }
                button(R.string.clear_profile) { reset(); home() }
            }
            button(R.string.connect_cable) { connectCable() }
        } ?: hero(R.string.connect_cable) { connectCable() }
        label(R.string.cable_hint, 15f)
        button(R.string.enet) { enet() }
        button(R.string.quick_link) { quickLink() }
        label(R.string.offline_profile, 20f)
        choice(R.string.enter_version, R.string.enter_detail, R.drawable.ic_car) {
            reset()
            identify(null)
        }
        choice(R.string.import_report, R.string.import_detail, R.drawable.ic_save) {
            try { picker.launch(localDocument("application/json")) }
            catch (_: android.content.ActivityNotFoundException) { label(R.string.report_invalid) }
        }
        label(R.string.flash_summary, 15f)
        label(R.string.lab_scope, 14f)
    }

    private fun quickLink() {
        start()
        label(R.string.quick_link, 24f)
        label(R.string.link_local)
        status()
        result.setText(R.string.link_settling)
        readLocal({
            val check = EthernetSetup.inspect(getSystemService(ConnectivityManager::class.java))
            val hint = if (check.message == R.string.no_adapter || check.message == R.string.link_no_ip) {
                try { UsbLinkHint.message(applicationContext) }
                catch (_: RuntimeException) { R.string.usb_hint_unavailable }
            } else null
            check to hint
        }) {
            result.setText(it?.first?.message ?: R.string.bad_link)
            it?.second?.let { message -> label(message, 15f) }
            if (it?.first?.message in setOf(R.string.no_adapter, R.string.link_no_ip,
                    R.string.link_wrong_ip, R.string.link_prefix, R.string.link_nbt_default)) {
                label(R.string.lease_help, 14f)
                button(R.string.lease_start) { enet(requestEthernet = true) }
            }
            linkHelp(includeReason = false)(it?.first)
            button(R.string.recheck) { quickLink() }
            button(R.string.home) { home() }
        }
    }

    override fun reviewObservation(report: ProfileReport) {
        releaseEthernet()
        reset()
        identify(report)
    }

    private fun reportMessage(report: ProfileReport): Int = when (report.reason) {
        null -> R.string.offline_declaration
        Evidence.Reason.NO_IPV4 -> R.string.report_no_ip
        Evidence.Reason.IPV4_WRONG_RANGE -> {
            // Older shared-cable reports sometimes retained the initial direct-link error.
            val link = report.link
            if (link?.prefix == 24 && link.range in setOf(LinkSummary.Range.PRIVATE_10,
                    LinkSummary.Range.PRIVATE_172, LinkSummary.Range.PRIVATE_192))
                sharedCableMessage(link.detail) ?: R.string.link_wrong_ip else R.string.link_wrong_ip
        }
        Evidence.Reason.IPV4_WRONG_PREFIX -> R.string.link_prefix
        Evidence.Reason.NO_ADAPTER -> R.string.report_no_link
        Evidence.Reason.ROUTE -> sharedCableMessage(report.link?.detail) ?: R.string.cable_route
        Evidence.Reason.ENET_UNKNOWN -> when (report.link?.detail) {
            LinkSummary.Detail.LOCAL_ROUTE_VERIFIED -> R.string.cable_local_verified
            LinkSummary.Detail.NO_REPLY -> R.string.cable_no_reply
            LinkSummary.Detail.UNREADABLE -> R.string.cable_unreadable
            else -> R.string.report_unknown
        }
        else -> R.string.report_unknown
    }

    private fun identify(report: ProfileReport?) {
        start()
        label(R.string.identify_offline, 25f)
        val family = report?.family ?: EnetIdentity.Family.UNKNOWN
        if (report != null) group {
            label(when (family) {
                EnetIdentity.Family.CLASSIC -> R.string.report_classic
                EnetIdentity.Family.EVO -> R.string.report_evo
                EnetIdentity.Family.UNKNOWN -> reportMessage(report)
            })
            if (family == EnetIdentity.Family.UNKNOWN && report.reason in
                setOf(Evidence.Reason.NO_ADAPTER, Evidence.Reason.NO_IPV4, Evidence.Reason.IPV4_WRONG_RANGE,
                    Evidence.Reason.IPV4_WRONG_PREFIX, Evidence.Reason.ROUTE, Evidence.Reason.ENET_UNKNOWN)) {
                button(R.string.connect_cable) { connectCable() }
                button(R.string.quick_link) { quickLink() }
            }
        }
        label(R.string.version_help, 15f)
        val version = field(R.string.software_label)
        if (report?.firmware != null) {
            version.setText(report.firmware)
            version.isEnabled = false
        } else if (report?.screenReference != null) {
            version.setText(report.screenReference)
            label(R.string.reference_declaration, 14f)
        }
        label(R.string.hmi_declared, 20f)
        label(R.string.hmi_help, 14f)
        val hints = listOf(
            R.string.hmi_unsure to HmiHint.UNKNOWN,
            R.string.hmi_4 to HmiHint.ID4,
            R.string.hmi_5 to HmiHint.ID5,
            R.string.hmi_6 to HmiHint.ID6
        )
        val choices = RadioGroup(this)
        for ((title, hint) in hints) {
            choices.addView(MaterialRadioButton(this).apply {
                id = android.view.View.generateViewId()
                tag = hint
                setText(title)
                setTextColor(getColor(R.color.ink))
                isSaveEnabled = false
                minHeight = (48 * resources.displayMetrics.density).toInt()
            })
        }
        choices.check(choices.getChildAt(0).id)
        body.addView(choices)
        button(R.string.review_profile) {
            val hint = choices.findViewById<RadioButton>(choices.checkedRadioButtonId).tag as HmiHint
            val input = version.text?.toString().orEmpty()
            val tag = ProfileReport.normalize(input) ?: input
            val profile = UnitProfiles.resolve(family, tag, hint)
            current = profile
            evidence = PublishedEvidence.lookup(profile, tag)
            imported = report?.reason != null
            fromReport = family != EnetIdentity.Family.UNKNOWN
            version.text?.clear()
            val annotated = if (profile == HeadProfile.CONFLICT || profile == HeadProfile.INVALID) null
                else (report ?: ProfileReport(family, null, null)).withReference(tag)
            showProfile(annotated)
        }
    }

    override fun modules() = showProfile(null)

    private fun showProfile(annotated: ProfileReport?) {
        start(2)
        val profile = current
        if (profile == null) {
            label(R.string.profile_list, 25f)
            label(R.string.flash_summary)
            label(R.string.lab_scope)
            for (route in listOf(ProfileCatalog.NBT, ProfileCatalog.EARLY_EVO,
                    ProfileCatalog.EVO_FIVE, ProfileCatalog.EVO_SIX)) group {
                label(route.title, 20f)
                label(route.detail, 15f)
                features(checkNotNull(route.module))
                label(R.string.flash_blocked, 14f)
            }
            button(R.string.enter_version) { identify(null) }
            return
        }
        val route = ProfileCatalog.forProfile(profile)
        label(R.string.profile_result, 25f)
        if (annotated != null) group {
            label(R.string.reference_declaration, 14f)
            label(R.string.software_label, 21f).text = annotated.screenReference
            button(R.string.export_reference) { exportReference(annotated) }
            result = label(R.string.reference_private, 14f)
        }
        group {
            label(route.title, 22f)
            label(when {
                fromReport -> R.string.from_report
                imported -> R.string.from_incomplete
                else -> R.string.from_screen
            }, 14f)
            label(route.detail)
            route.module?.let(::features)
            evidence?.let { match ->
                val feature = when {
                    match.androidAuto && match.carPlay -> R.string.pair
                    match.androidAuto -> R.string.aa_name
                    else -> R.string.carplay_name
                }
                label(R.string.reports_for_version, 15f).text =
                    getString(R.string.reports_for_version, getString(feature))
                match.detail?.let { label(it, 15f) }
            }
        }
        group {
            label(R.string.required, 20f)
            label(R.string.lab_lock, 15f)
            if (route.module?.archive() != null) {
                button(R.string.prepared_open) { preparation(route) }
            }
            if (route.module?.archive() != null) button(R.string.vault_open) { showVault(route) }
            if (route.inventory != null) button(R.string.review_inventory) { inventory(route) }
            route.localArchive?.let {
                button(R.string.bench_open) { bench() }
                button(R.string.audit_classic_zip) {
                    try { zipPicker.launch(localDocument("application/zip")) }
                    catch (_: android.content.ActivityNotFoundException) { label(R.string.audit_unreadable) }
                }
            }
        }
        route.module?.let { module ->
            if (ManagerCompanion.supports(module.target())) {
                button(R.string.manager_companion) { ManagerCompanion.show(this, module.target()) }
            }
            button(R.string.module_source) {
                val note = buildString {
                    append(module.credit()).append("\n\n").append(module.reference())
                    evidence?.let { append("\n\n").append(it.source) }
                    module.archive()?.let { pin ->
                        append("\n\n").append(pin.filename).append("\nSHA-256\n").append(pin.sha256)
                    }
                }
                MaterialAlertDialogBuilder(this).setTitle(route.title).setMessage(note)
                    .setPositiveButton(android.R.string.ok, null).show()
            }
        }
        button(R.string.restart_profile) { reset(); home() }
    }

    private fun preparation(
        route: ProfileCatalog, action: LocalPreparation.Action = LocalPreparation.Action.READ
    ) {
        if (busy || route != currentRoute) return
        start()
        label(route.title, 24f)
        label(R.string.prepared_open, 20f)
        status()
        result.setText(R.string.waiting)
        val app = applicationContext
        readLocal({ LocalPreparation.run(app, route, action) }) { state ->
            if (route != currentRoute) return@readLocal
            val report = state?.report
            result.text = when {
                state == null -> getString(R.string.prepared_error)
                !state.available -> getString(R.string.prepared_missing)
                state.inconsistent -> getString(R.string.prepared_damaged)
                report == null -> getString(R.string.prepared_empty)
                else -> getString(R.string.prepared_verified, report.files, report.bytes, report.sha256)
            }
            label(when (route) {
                ProfileCatalog.NBT -> R.string.prepared_classic
                ProfileCatalog.EARLY_EVO -> R.string.prepared_evo
                ProfileCatalog.EVO_FIVE -> R.string.prepared_five
                else -> R.string.prepared_six
            }, 15f)
            if (state?.available == true) {
                if (report != null || state.inconsistent) {
                    button(R.string.prepared_remove) {
                        MaterialAlertDialogBuilder(this)
                            .setMessage(R.string.prepared_confirm)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.prepared_remove_yes) { _, _ ->
                                if (!isFinishing && !isDestroyed) {
                                    preparation(route, LocalPreparation.Action.REMOVE)
                                }
                            }.show()
                    }
                } else {
                    button(R.string.prepared_create) { preparation(route, LocalPreparation.Action.PREPARE) }
                }
            }
            label(R.string.prepared_scope, 14f)
            button(R.string.vault_open) { showVault(route) }
            button(R.string.profile_result) { modules() }
        }
    }

    private fun bench() {
        check(current == HeadProfile.NBT_CLASSIC)
        start()
        label(R.string.bench_title, 24f)
        label(R.string.bench_help)
        var includeCarPlay = false
        group {
            label(R.string.bench_plan, 20f)
            toggle(R.string.add_carplay, false) { includeCarPlay = it }
            button(R.string.bench_run) {
                val combined = includeCarPlay
                start()
                label(R.string.bench_title, 24f)
                label(if (combined) R.string.pair else R.string.aa_name)
                status()
                result.setText(R.string.bench_running)
                readLocal({
                    Scenario.values().associateWith { ClassicBench.run(combined, it) }
                }) { outcomes ->
                    val expected = if (combined) 2 else 1
                    fun matches(scenario: Scenario): Boolean {
                        val run = outcomes?.get(scenario) ?: return false
                        if (!run.unchanged) return false
                        return when (scenario) {
                            Scenario.DAMAGED_BACKUP -> run.refused && !run.backupVerified &&
                                !run.stagedVerified && !run.interrupted && !run.restored && run.items == 0
                            Scenario.NORMAL, Scenario.INTERRUPTED -> run.backupVerified && run.stagedVerified &&
                                run.restored && !run.refused && run.items == expected &&
                                (run.interrupted == (scenario == Scenario.INTERRUPTED))
                        }
                    }
                    result.setText(if (Scenario.values().all(::matches)) R.string.bench_success
                        else R.string.bench_failure)
                    for ((scenario, title, detail) in listOf(
                        Triple(Scenario.NORMAL, R.string.bench_normal, R.string.bench_normal_ok),
                        Triple(Scenario.INTERRUPTED, R.string.bench_loss, R.string.bench_loss_ok),
                        Triple(Scenario.DAMAGED_BACKUP, R.string.bench_corrupt, R.string.bench_corrupt_ok)
                    )) group {
                        label(title, 20f)
                        label(if (matches(scenario)) detail else R.string.bench_failure, 15f)
                    }
                    label(R.string.bench_caveat, 14f)
                    button(R.string.bench_again) { bench() }
                    button(R.string.profile_result) { modules() }
                }
            }
        }
        button(R.string.profile_result) { modules() }
    }

    private fun features(module: ProjectionModule) {
        fun line(name: Int, support: Support) {
            val text = when (support) {
                Support.UNVERIFIED -> R.string.support_unknown
                Support.DOCUMENTED -> R.string.support_documented
                Support.LOCAL_AUDIT -> R.string.support_audit
                Support.EMBEDDED_PREVIEW -> R.string.support_preview
            }
            label(name, 15f).text = getString(R.string.feature_status, getString(name), getString(text))
        }
        line(R.string.aa_name, module.androidAuto())
        line(R.string.carplay_name, module.carPlay())
    }

    private fun inventory(route: ProfileCatalog) {
        check(route == ProfileCatalog.forProfile(requireNotNull(current)) && route.inventory != null)
        start()
        label(route.title, 24f)
        status()
        result.setText(R.string.fetching)
        readLocal({ ModuleAudit(applicationContext).embedded() }) { report ->
            if (report == null) result.setText(R.string.package_error)
            else {
                result.text = getString(R.string.audit_ok, report.files)
                label(R.string.source)
                label(R.string.plan_help)
                var includeCarPlay = false
                var selectionChanged: () -> Unit = {}
                toggle(R.string.add_carplay, false) {
                    includeCarPlay = it
                    selectionChanged()
                }
                button(R.string.id4_plan_open) { Id4Plan.show(this, report, includeCarPlay) }
                button(R.string.plan_detail) {
                    val files = route.preview(report, includeCarPlay)
                    MaterialAlertDialogBuilder(this).setTitle(route.title)
                        .setMessage(files.joinToString("\n") { it.path } + "\n\nSHA-256 · ZIP\n" + report.sha)
                        .setPositiveButton(android.R.string.ok, null).show()
                }
                selectionChanged = componentTrial(route, report) { includeCarPlay }
            }
            button(R.string.profile_result) { modules() }
        }
    }

    internal fun updateLabel(id: Int, size: Float = 16f) = label(id, size)
    internal fun updateButton(id: Int, click: () -> Unit) { button(id, click) }

    override fun about() {
        start(3)
        label(R.string.info, 25f)
        updates.render()
        group {
            label(R.string.lab_scope)
            label(R.string.credits, 14f)
            button(R.string.terms) {
                val names = arrayOf("NOTICE.md", "LICENSE.md", "LICENSE-GPL-3.0.txt",
                    "GPL-PERMISSIONS.md", "THIRD-PARTY-LICENSES.txt")
                MaterialAlertDialogBuilder(this).setTitle(R.string.terms).setItems(names) { _, i ->
                    val text = assets.open(names[i]).bufferedReader().use { it.readText() }
                    MaterialAlertDialogBuilder(this).setTitle(names[i]).setMessage(text)
                        .setPositiveButton(android.R.string.ok, null).show()
                }.show()
            }
        }
        label(R.string.diagnostic_help)
        button(R.string.open_diagnostics) {
            reset()
            enet()
        }
    }

    override fun onDestroy() {
        updates.close()
        worker.shutdownNow()
        super.onDestroy()
    }
}
