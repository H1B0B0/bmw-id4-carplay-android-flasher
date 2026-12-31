// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.id4.studio.LinkSummary.Detail
import java.util.concurrent.Executors

internal abstract class StudioDiagnostics : StudioSurface() {
    protected fun sharedCableMessage(detail: Detail?): Int? = when (detail) {
        Detail.ISOLATION -> R.string.cable_isolate
        Detail.CABLE_AMBIGUOUS, Detail.CABLE_ADDRESS -> R.string.cable_address
        Detail.CELLULAR_INTERFACE -> R.string.cable_cellular_interface
        Detail.OTHER_NETWORK -> R.string.cable_other
        Detail.OTHER_INTERFACE -> R.string.cable_other_interface
        Detail.NET_METADATA -> R.string.cable_net_metadata
        Detail.NET_VPN -> R.string.cable_net_vpn
        Detail.NET_TRANSPORT -> R.string.cable_net_transport
        Detail.NET_DUPLICATE -> R.string.cable_net_duplicate
        Detail.NET_ETH_INTERNET -> R.string.cable_net_internet
        Detail.NET_ETH_VALIDATED -> R.string.cable_eth_validated
        Detail.NET_ETH_LOCAL_VALIDATED -> R.string.cable_eth_local_validated
        Detail.NET_ETH_CAPTIVE_PORTAL -> R.string.cable_eth_captive_portal
        Detail.NET_ETH_BOTH -> R.string.cable_eth_both
        Detail.NET_MODEM -> R.string.cable_net_modem
        Detail.NET_MOBILE_ADDRESS -> R.string.cable_mobile_address
        Detail.NET_MOBILE_MISMATCH -> R.string.cable_mobile_mismatch
        Detail.NET_MOBILE_ROUTE -> R.string.cable_mobile_route
        Detail.NET_BOUND -> R.string.cable_net_bound
        Detail.NET_DEFAULT -> R.string.cable_net_default
        Detail.CABLE_ROUTE, Detail.OVERLAP -> R.string.cable_route
        Detail.PIN_FAILED -> R.string.cable_pin
        Detail.PIN_DENIED -> R.string.cable_pin_denied
        Detail.PIN_UNSUPPORTED -> R.string.cable_pin_unsupported
        Detail.PIN_INTERFACE -> R.string.cable_pin_interface
        Detail.PIN_DESCRIPTOR -> R.string.cable_pin_descriptor
        Detail.PIN_TIMEOUT -> R.string.cable_pin_timeout
        Detail.BIND -> R.string.cable_bind
        Detail.CHANGED -> R.string.cable_changed
        else -> null
    }

    protected abstract fun reviewObservation(report: ProfileReport)
    internal var diagnostics: Diagnostics? = null
    internal var cablePort: CablePort? = null
    private var cableRead: EthernetCall? = null
    internal var localEthernetBind: ((android.net.Network, java.net.Inet4Address) -> Unit)? = null
    private val diagnosticWorker = Executors.newSingleThreadExecutor()
    private var running = false
    private var pendingReport: String? = null
    protected val diagnosticBusy get() = running || pendingReport != null
    @Volatile private var heldEthernet: EthernetLease? = null
    private var standaloneRead: EthernetCall? = null
    private val settingsTimer = Handler(Looper.getMainLooper())
    private var settingsLease: EthernetLease? = null
    private var settingsDeadline = 0L
    private var recheckUponReturn: (() -> Unit)? = null
    private val settingsExpired = Runnable {
        if (settingsLease != null && settingsLease === heldEthernet) releaseEthernet()
    }

    private fun finishSettings() {
        settingsTimer.removeCallbacks(settingsExpired)
        settingsLease = null
        recheckUponReturn = null
    }

    private val ethernetSettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val request = settingsLease ?: return@registerForActivityResult
        val recheck = recheckUponReturn
        finishSettings()
        if (request !== heldEthernet || !request.active) return@registerForActivityResult
        if (isFinishing || isDestroyed || SystemClock.elapsedRealtime() >= settingsDeadline) releaseEthernet()
        else recheck?.invoke()
    }

    protected fun releaseEthernet() {
        cableRead?.close()
        cableRead = null
        finishSettings()
        heldEthernet?.close()
        heldEthernet = null
    }

    override fun onStop() {
        standaloneRead?.close()
        standaloneRead = null
        if (isFinishing || settingsLease == null || settingsLease !== heldEthernet) releaseEthernet()
        super.onStop()
    }

    /** Android decides whether this device exposes wired IP settings. Never changes them. */
    protected fun linkHelp(includeReason: Boolean): (EthernetSetup.Check?) -> Unit {
        val reason = label(R.string.bad_link, 15f)
        val binding = label(R.string.link_bound, 15f)
        val advice = label(R.string.link_manual, 15f)
        val settings = button(R.string.link_settings) {
            try {
                startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                advice.setText(R.string.link_settings_missing)
            } catch (_: SecurityException) {
                advice.setText(R.string.link_settings_missing)
            }
        }
        fun update(check: EthernetSetup.Check?) {
            val id = check?.message
            reason.visibility = if (includeReason && id != null && id != check.issue) View.VISIBLE else View.GONE
            if (id != null) reason.setText(id)
            binding.visibility = if (check?.localBind == null) View.GONE else View.VISIBLE
            check?.localBind?.let { binding.setText(it) }
            val configure = id == R.string.link_prefix || id == R.string.link_no_ip ||
                id == R.string.link_wrong_ip || id == R.string.link_conflict ||
                id == R.string.link_nbt_default || id == R.string.link_route_missing ||
                id == R.string.no_adapter || id == R.string.link_internet_declared
            advice.visibility = if (configure) View.VISIBLE else View.GONE
            advice.setText(if (id == R.string.no_adapter) R.string.link_no_interface else R.string.link_manual)
            settings.visibility = if (heldEthernet == null) advice.visibility else View.GONE
        }
        update(null)
        return ::update
    }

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

    protected fun connectCable() = openCable(null)

    private fun localCheckDetail(message: Int?): Detail? = when (message) {
        R.string.cable_pin -> Detail.PIN_FAILED
        R.string.cable_pin_denied -> Detail.PIN_DENIED
        R.string.cable_pin_unsupported -> Detail.PIN_UNSUPPORTED
        R.string.cable_pin_interface -> Detail.PIN_INTERFACE
        R.string.cable_pin_descriptor -> Detail.PIN_DESCRIPTOR
        R.string.cable_pin_timeout -> Detail.PIN_TIMEOUT
        R.string.cable_route -> Detail.CABLE_ROUTE
        R.string.cable_bind -> Detail.BIND
        R.string.cable_changed -> Detail.CHANGED
        else -> null
    }

    private fun openCable(expected: CableInterface?, afterTimeout: Boolean = false) {
        if (busy) return
        releaseEthernet()
        page(R.string.connect_cable, R.string.cable_hint)
        val call = EthernetCall()
        cableRead = call
        var cancelled = false
        val cancelWait = button(android.R.string.cancel) {}.apply {
            visibility = View.GONE
            setOnClickListener {
                if (cableRead === call) {
                    cancelled = true
                    releaseEthernet()
                    visibility = View.GONE
                }
            }
        }
        // A second check after releasing an Android request must not restart the wait.
        val port = cablePort ?: CableSession(getSystemService(ConnectivityManager::class.java),
            waitForPin = expected == null, waiting = { seconds ->
                runOnUiThread {
                    if (cableRead === call && running && !isDestroyed && !isFinishing) {
                        result.text = getString(R.string.cable_pin_wait, seconds)
                        cancelWait.visibility = View.VISIBLE
                    }
                }
            })
        val retry = button(R.string.recheck) { connectCable() }.apply { visibility = View.GONE }
        val find = button(R.string.find_gateway) {}.apply { visibility = View.GONE }
        val confirm = button(R.string.enet_start) {}.apply { visibility = View.GONE }
        var current = expected
        var rejectedLink: LinkSummary? = null
        button(R.string.home) { home() }

        fun stop(message: Int) {
            call.close()
            if (cableRead === call) cableRead = null
            val hint = if (message == R.string.cable_isolate)
                sharedCableMessage(rejectedLink?.detail) ?: message else message
            result.setText(hint)
            retry.visibility = View.VISIBLE
            find.visibility = View.GONE
            confirm.visibility = View.GONE
            val detail = when (message) {
                // A stale or cancelled observation must never be offered for export.
                R.string.cable_changed, R.string.cable_wait_cancelled -> return
                R.string.cable_isolate -> rejectedLink?.detail ?: Detail.ISOLATION
                R.string.cable_local_verified -> Detail.LOCAL_ROUTE_VERIFIED
                R.string.cable_no_reply -> Detail.NO_REPLY
                R.string.cable_unreadable -> Detail.UNREADABLE
                else -> localCheckDetail(message) ?: return
            }
            val observation = Evidence().apply {
                ethernet = if (detail == Detail.CELLULAR_INTERFACE) null else true
                route = detail == Detail.LOCAL_ROUTE_VERIFIED || detail == Detail.NO_REPLY || detail == Detail.UNREADABLE
                reason = if (route == true) Evidence.Reason.ENET_UNKNOWN else Evidence.Reason.ROUTE
                linkSummary = current?.let { LinkObservation.of(it, detail) } ?: rejectedLink
            }
            button(R.string.report) { exportReport(observation) }
            button(R.string.enter_version) { reviewObservation(ProfileReport.observed(observation)) }
        }
        fun active(): Boolean {
            if (cableRead === call && !isFinishing && !isDestroyed) return true
            stop(if (cancelled) R.string.cable_wait_cancelled else R.string.cable_changed)
            return false
        }
        fun failed(error: Throwable, fallback: Int) = stop((error as? LinkIssue)?.reason ?: fallback)
        fun identify(cable: CableInterface, address: java.net.Inet4Address) {
            if (busy || !active()) return
            confirm.visibility = View.GONE
            runTask({ port.identify(call, cable, address) }) { response ->
                if (!active()) return@runTask
                response.onFailure { failed(it, R.string.cable_unreadable) }.onSuccess { identity ->
                    val observation = observationOf(identity).apply {
                        linkSummary = LinkObservation.of(cable, Detail.READY)
                    }
                    stop(R.string.unknown)
                    result.text = identityText(identity, observation)
                    if (identity.family != EnetIdentity.Family.UNKNOWN) {
                        label(R.string.family_only)
                        button(R.string.review_profile) {
                            reviewObservation(ProfileReport.observed(observation))
                        }
                    }
                    button(R.string.report) { exportReport(observation) }
                }
            }
        }
        fun discover(cable: CableInterface) {
            if (busy || !active()) return
            find.visibility = View.GONE
            runTask({ port.discover(call, cable) }) { answer ->
                if (!active()) return@runTask
                answer.onFailure { failed(it, R.string.cable_no_reply) }.onSuccess { address ->
                    if (!cable.accepts(address)) return@onSuccess stop(R.string.cable_changed)
                    result.text = getString(R.string.cable_found, address.hostAddress)
                    confirm.setOnClickListener { identify(cable, address) }
                    confirm.visibility = View.VISIBLE
                }
            }
        }
        fun offer(cable: CableInterface) {
            result.setText(R.string.cable_ready)
            find.visibility = View.VISIBLE
            fun ask() {
                if (busy || !active()) return
                MaterialAlertDialogBuilder(this).setTitle(R.string.find_gateway)
                    .setMessage(R.string.discovery_consent)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.ask_once) { _, _ -> discover(cable) }.show()
            }
            find.setOnClickListener { ask() }
            ask()
        }
        runTask({
            // Sharing can start a moment after the adapter appears. No request or packet during settling.
            fun checkPort(): CableInterface? = try {
                port.check(call)
            } catch (error: Exception) {
                val detail = localCheckDetail((error as? LinkIssue)?.reason) ?: Detail.BIND
                rejectedLink = LinkObservation.of(CableInterface.privateCandidate(), detail)
                throw error
            }
            var cable = checkPort()
            if (!afterTimeout && expected == null && cable == null && !port.privateCablePresent()) {
                for (attempt in 1..8) {
                    Thread.sleep(250)
                    call.requireOpen()
                    cable = checkPort()
                    if (cable != null) break
                }
            }
            val shared = cable == null && port.privateCablePresent()
            if (shared && expected == null) rejectedLink = LinkObservation.rejected(
                getSystemService(ConnectivityManager::class.java), CableInterface.privateCandidate(), port.isolationDetail())
            cable to shared
        }) { check ->
            cancelWait.visibility = View.GONE
            if (!active()) return@runTask
            check.onFailure { failed(it, R.string.cable_bind) }.onSuccess { (cable, shared) ->
                when {
                    expected != null && cable != expected -> stop(R.string.cable_changed)
                    cable != null -> {
                        current = cable
                        if (cable.localOnly) stop(R.string.cable_local_verified) else offer(cable)
                    }
                    shared -> stop(R.string.cable_isolate)
                    afterTimeout -> stop(R.string.cable_changed)
                    else -> enet(requestEthernet = true, followSharing = true)
                }
            }
        }
    }

    private fun observationOf(identity: EnetIdentity) = Evidence().apply {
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

    private fun identityText(identity: EnetIdentity, value: Evidence) = when (identity.family) {
        EnetIdentity.Family.CLASSIC -> getString(R.string.report_classic)
        EnetIdentity.Family.EVO -> getString(R.string.evo, value.observedVersion ?: getString(R.string.unread))
        EnetIdentity.Family.UNKNOWN -> getString(R.string.unknown)
    }

    protected fun enet(requestEthernet: Boolean = false, followSharing: Boolean = false) {
        releaseEthernet()
        page(R.string.enet, R.string.enet_help)
        val link = button(R.string.link) {}
        val request = button(R.string.lease_start) {}
        val release = button(R.string.lease_stop) {}
        release.visibility = View.GONE
        val configure = button(R.string.lease_settings) {}
        configure.visibility = View.GONE
        val leaseInfo = label(R.string.lease_help, 14f)
        val usb = label(R.string.usb_hint_unavailable, 14f)
        usb.visibility = View.GONE
        val help = linkHelp(includeReason = true)
        val discover = button(R.string.find_gateway) {}
        val gateway = field(R.string.gateway)
        label(R.string.enet_consent)
        val identify = button(R.string.enet_start) {}
        val familyNote = label(R.string.family_only)
        var evidence: Evidence? = null
        var verified: EthernetSetup.Verified? = null
        var activeRead: EthernetCall? = null
        lateinit var refreshLocal: () -> Unit
        val export = button(R.string.report) { evidence?.let(::exportReport) }
        val review = button(R.string.review_profile) {
            val observation = evidence ?: return@button
            releaseEthernet()
            reviewObservation(ProfileReport.observed(observation))
        }
        button(R.string.home) { home() }

        fun report(value: Evidence? = null) {
            evidence = value
            export.visibility = if (value == null) View.GONE else View.VISIBLE
            val knownFamily = value != null && value.family != EnetIdentity.Family.UNKNOWN
            review.visibility = if (knownFamily) View.VISIBLE else View.GONE
            familyNote.visibility = review.visibility
        }

        fun allowDiagnostics(enabled: Boolean) {
            discover.isEnabled = enabled
            identify.isEnabled = enabled
        }

        fun usbHint(visible: Boolean) {
            usb.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) usb.setText(try { UsbLinkHint.message(applicationContext) }
                catch (_: RuntimeException) { R.string.usb_hint_unavailable })
        }

        fun <T> step(failure: Int, read: (Diagnostics) -> T, local: Boolean = false,
                     explicitGateway: String? = null, success: (T) -> Unit) {
            if (busy || settingsLease != null) return
            val lease = heldEthernet
            val selected = lease?.network
            if (lease != null && selected == null) return
            val revision = lease?.revision
            val previous = verified
            if (selected != null && !local && previous == null) return
            if (!local && previous?.manualOnly == true && explicitGateway == null) return
            val call = EthernetCall()
            if (selected == null) standaloneRead = call
            activeRead = call
            report()
            help(null)
            usbHint(false)
            gateway.isEnabled = false
            configure.visibility = View.GONE
            var setup: EthernetSetup.Check? = null
            var lateCable: CableInterface? = null
            var summary: LinkSummary? = null
            var sharedFailure: Int? = null
            runTask<T?>({
                call.requireOpen()
                val injected = diagnostics
                if (injected != null && selected == null) return@runTask read(injected)
                val cm = getSystemService(ConnectivityManager::class.java)
                if (local || selected == null) {
                    val testBind = localEthernetBind?.takeIf { injected != null }
                    val check = when {
                        !local -> EthernetSetup.inspectNow(cm)
                        selected == null -> EthernetSetup.inspect(cm)
                        testBind != null -> EthernetSetup.inspectSelected(cm, selected, testBind)
                        else -> EthernetSetup.inspectSelected(cm, selected)
                    }
                    setup = check
                    if (check.issue != null) {
                        val refused = check.rejected
                        val tether = refused != null && CableInterface.isCableHost(refused.ip)
                        var detail = when (check.message) {
                            R.string.link_wrong_ip -> when {
                                !tether -> Detail.DIRECT_ONLY
                                refused.prefix != 24 -> Detail.PREFIX
                                else -> Detail.ISOLATION
                            }
                            R.string.link_prefix -> Detail.PREFIX
                            R.string.link_no_ip, R.string.no_adapter -> Detail.NO_ADDRESS
                            R.string.link_multi -> Detail.AMBIGUOUS
                            R.string.link_bind_failed -> Detail.BIND
                            R.string.link_shared -> Detail.ISOLATION
                            else -> Detail.ROUTE
                        }
                        // Only a local check may change mode. Never retry a datagram or a vehicle read.
                        // Require the very same visible network, interface, host and /24. CableSession
                        // independently verifies isolation and a local-only bind before any consent.
                        if (local && tether && refused.prefix == 24 &&
                            (selected == null || refused.network == selected)) {
                            val port = cablePort ?: CableSession(cm, waiting = { seconds ->
                                runOnUiThread {
                                    if (activeRead === call && running && !isDestroyed && !isFinishing)
                                        result.text = getString(R.string.cable_pin_wait, seconds)
                                }
                            })
                            try {
                                val candidate = port.check(call)
                                if (candidate != null) {
                                    if (refused.matches(candidate)) lateCable = candidate
                                    else detail = Detail.CHANGED
                                } else detail = port.isolationDetail()
                            } catch (issue: Exception) {
                                call.requireOpen()
                                detail = localCheckDetail((issue as? LinkIssue)?.reason) ?: Detail.BIND
                            }
                            if (lateCable == null)
                                sharedFailure = sharedCableMessage(detail) ?: R.string.cable_isolate
                        }
                        summary = LinkObservation.of(cm, selected ?: refused?.network, detail)
                    }
                    if (selected != null && check.verified?.manualOnly == true) {
                        // Local bind only. Do not mark the link ready for general discovery.
                        if (!ManualEnetRoute.validLayout(cm, selected, check.verified))
                            throw LinkIssue(R.string.bad_link)
                        return@runTask null
                    }
                    check.issue?.let { throw LinkIssue(it) }
                }
                try {
                    if (selected == null) {
                        val bound = setup?.verified ?: throw LinkIssue(R.string.bad_link)
                        if (!local) setup = null
                        call.requireOpen()
                        return@runTask read(EthernetReader(cm, Evidence(), call, acceptsNetwork = {
                            EthernetSetup.matches(cm, it, bound)
                        }))
                    }
                    val reference = (if (local) setup?.verified else previous)
                        ?: throw LinkIssue(R.string.bad_link)
                    val manualTarget = if (reference.manualOnly) {
                        EnetIdentity.gateway(requireNotNull(explicitGateway)) as java.net.Inet4Address
                    } else null
                    fun accepts(actual: android.net.Network): Boolean {
                        val valid = heldEthernet === lease && lease.revision == revision &&
                            actual == selected && if (manualTarget == null) EthernetSetup.matches(cm, actual, reference)
                            else ManualEnetRoute.verify(cm, actual, manualTarget, reference)
                        if (!valid) call.close()
                        return valid
                    }
                    fun requireUnchanged() {
                        call.requireOpen()
                        if (!accepts(selected)) throw LinkIssue(R.string.bad_link)
                    }
                    requireUnchanged()
                    val reader = injected ?: EthernetReader(cm, Evidence(), call,
                        manualIdentity = manualTarget?.let { expected ->
                            { target -> selected.takeIf { target == expected && accepts(it) } }
                        }, acceptsNetwork = ::accepts)
                    read(reader).also {
                        // The optional Evo version read may have returned only a family.
                        requireUnchanged()
                    }
                } catch (issue: LinkIssue) {
                    // A discovery request is never replayed when a cable appears or changes.
                    setup = EthernetSetup.explain(cm)?.let { EthernetSetup.Check(it) }
                    throw issue
                }
            }) { outcome ->
                call.close()
                if (activeRead === call) activeRead = null
                if (selected == null) {
                    if (standaloneRead !== call) {
                        gateway.isEnabled = true
                        gateway.text?.clear()
                        allowDiagnostics(false)
                        result.setText(R.string.lease_released)
                        return@runTask
                    }
                    standaloneRead = null
                }
                // A late result must not repopulate the UI after detach, cancel or onStop.
                if (heldEthernet !== lease || lease?.network != selected) return@runTask
                if (lease?.revision != revision) {
                    // Coalesce all changes during this read. Never replay a remote action.
                    refreshLocal()
                    return@runTask
                }
                // Recheck the identical isolated cable after releasing the Android request.
                // On loss or replacement, stop instead of returning to the direct flow.
                lateCable?.let { candidate ->
                    if (local && setup?.message == R.string.link_wrong_ip && outcome.isFailure) {
                        openCable(candidate)
                        return@runTask
                    }
                }
                gateway.isEnabled = true
                if (selected != null) {
                    if (local) verified = setup?.verified?.takeIf { outcome.isSuccess }
                    if (outcome.exceptionOrNull() is LinkIssue) {
                        verified = null
                        gateway.text?.clear()
                    }
                }
                help(setup.takeIf { sharedFailure == null })
                if (local || outcome.exceptionOrNull() is LinkIssue) {
                    allowDiagnostics(outcome.isSuccess)
                    if (verified?.manualOnly == true) {
                        discover.isEnabled = false
                        result.setText(R.string.lease_manual)
                    } else if (selected != null && outcome.isFailure && sharedFailure == null) {
                        configure.visibility = View.VISIBLE
                    }
                }
                usbHint(sharedFailure == null &&
                    setup?.message in setOf(R.string.no_adapter, R.string.link_no_ip, R.string.link_wrong_ip))
                outcome.onSuccess { value -> if (value != null) success(value) }.onFailure { error ->
                    val linkIssue = error as? LinkIssue
                    report(Evidence().apply {
                        linkSummary = summary
                        reason = when {
                            sharedFailure != null -> Evidence.Reason.ROUTE
                            setup?.message == R.string.link_wrong_ip -> Evidence.Reason.IPV4_WRONG_RANGE
                            setup?.message == R.string.link_prefix -> Evidence.Reason.IPV4_WRONG_PREFIX
                            linkIssue?.reason == R.string.no_adapter -> Evidence.Reason.NO_ADAPTER
                            linkIssue?.reason == R.string.no_ip -> Evidence.Reason.NO_IPV4
                            linkIssue != null || failure == R.string.bad_link -> Evidence.Reason.ROUTE
                            else -> Evidence.Reason.ENET_UNKNOWN
                        }
                        if (linkIssue != null) {
                            ethernet = linkIssue.reason != R.string.no_adapter
                            route = false
                        }
                    })
                    result.setText(sharedFailure ?: if (linkIssue?.reason == R.string.no_ip && setup?.message in
                        setOf(R.string.link_wrong_ip, R.string.link_prefix)) R.string.direct_only
                        else linkIssue?.reason ?: failure)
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
                    help(null)
                    result.setText(R.string.idle)
                }
            }
        })
        link.setOnClickListener {
            if (heldEthernet != null && !busy) {
                verified = null
                gateway.text?.clear()
                allowDiagnostics(false)
            }
            step(R.string.bad_link, Diagnostics::checkLocalLink, local = true) { result.setText(R.string.route) }
        }
        refreshLocal = {
            step(R.string.bad_link, Diagnostics::checkLocalLink, local = true) {
                result.setText(R.string.route)
            }
        }
        configure.setOnClickListener {
            val session = heldEthernet ?: return@setOnClickListener
            if (busy || isFinishing || isDestroyed || !session.active || settingsLease != null ||
                configure.visibility != View.VISIBLE) return@setOnClickListener
            verified = null
            gateway.text?.clear()
            gateway.isEnabled = false
            allowDiagnostics(false)
            report()
            help(null)
            usbHint(false)
            settingsLease = session
            settingsDeadline = SystemClock.elapsedRealtime() + 120_000L
            recheckUponReturn = {
                if (session.network == null) result.setText(R.string.lease_wait)
                else refreshLocal()
            }
            settingsTimer.postDelayed(settingsExpired, 120_000L)
            try {
                ethernetSettings.launch(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                finishSettings()
                result.setText(R.string.link_settings_missing)
            } catch (_: SecurityException) {
                finishSettings()
                result.setText(R.string.link_settings_missing)
            }
        }
        fun beginRequest(automatic: Boolean = false) {
            if (busy || heldEthernet != null || isFinishing || isDestroyed) return
            report()
            help(null)
            usbHint(false)
            gateway.text?.clear()
            gateway.isEnabled = false
            link.isEnabled = false
            allowDiagnostics(false)
            request.visibility = View.GONE
            release.visibility = View.VISIBLE
            configure.visibility = View.VISIBLE
            lateinit var session: EthernetLease
            session = EthernetLease(getSystemService(ConnectivityManager::class.java)) { state ->
                if (heldEthernet !== session) return@EthernetLease
                when (state) {
                    EthernetLease.State.REQUESTING -> result.setText(R.string.lease_wait)
                    EthernetLease.State.AVAILABLE, EthernetLease.State.CHANGED -> {
                        activeRead?.close()
                        verified = null
                        report()
                        gateway.text?.clear()
                        gateway.isEnabled = false
                        allowDiagnostics(false)
                        if (settingsLease === session) return@EthernetLease
                        usbHint(false)
                        help(null)
                        link.isEnabled = true
                        leaseInfo.setText(R.string.lease_held)
                        if (!busy) refreshLocal()
                        result.setText(R.string.lease_connected)
                    }
                    else -> {
                        val checkLateAddress = automatic && state == EthernetLease.State.TIMEOUT &&
                            settingsLease == null && !busy && !isFinishing && !isDestroyed
                        finishSettings()
                        heldEthernet = null
                        activeRead?.close()
                        verified = null
                        report()
                        gateway.text?.clear()
                        gateway.isEnabled = true
                        link.isEnabled = true
                        allowDiagnostics(false)
                        request.visibility = View.VISIBLE
                        release.visibility = View.GONE
                        configure.visibility = View.GONE
                        leaseInfo.setText(R.string.lease_help)
                        val unavailable = state == EthernetLease.State.TIMEOUT || state == EthernetLease.State.REFUSED
                        usbHint(unavailable)
                        help(if (unavailable) EthernetSetup.Check(R.string.no_adapter) else null)
                        result.setText(when (state) {
                            EthernetLease.State.TIMEOUT -> R.string.lease_timeout
                            EthernetLease.State.REFUSED -> R.string.lease_refused
                            EthernetLease.State.LOST -> R.string.lease_lost
                            else -> R.string.lease_released
                        })
                        if (checkLateAddress) {
                            // Tethering may create a downstream IPv4 without ever satisfying
                            // Android's requestNetwork. Recheck once, with no second lease.
                            val probe = EthernetCall()
                            standaloneRead = probe
                            runTask({
                                probe.requireOpen()
                                cablePort?.privateCablePresent() ?: CableInterface.privateCablePresent()
                            }) { late ->
                                probe.close()
                                if (standaloneRead !== probe) return@runTask
                                standaloneRead = null
                                if (late.getOrDefault(false)) openCable(null, afterTimeout = true)
                                else result.setText(R.string.lease_timeout)
                            }
                        }
                    }
                }
            }
            heldEthernet = session
            session.start()
        }
        request.setOnClickListener { beginRequest() }
        release.setOnClickListener { releaseEthernet() }
        discover.setOnClickListener {
            if (busy || !discover.isEnabled) return@setOnClickListener
            val approvedLease = heldEthernet
            val approvedRevision = approvedLease?.revision
            MaterialAlertDialogBuilder(this).setTitle(R.string.find_gateway)
                .setMessage(R.string.discovery_consent)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.ask_once) { _, _ ->
                    if (!busy && discover.isEnabled && approvedLease === heldEthernet &&
                        approvedLease?.revision == approvedRevision) {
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
            if (busy || !identify.isEnabled) return@setOnClickListener
            val target = gateway.text.toString().trim()
            if (runCatching { EnetIdentity.gateway(target) }.isFailure) {
                help(null)
                result.setText(if (target == Probe.HOST) R.string.link_headunit else R.string.no_gateway)
                report(Evidence().apply { reason = Evidence.Reason.ENET_UNKNOWN })
                return@setOnClickListener
            }
            step(R.string.unknown, { it.identify(target) }, explicitGateway = target) { identity ->
                val value = observationOf(identity)
                report(value)
                result.text = identityText(identity, value)
            }
        }
        if (requestEthernet) beginRequest(automatic = followSharing)
    }

    private fun exportReport(evidence: Evidence) {
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val data = evidence.json(version, Build.VERSION.SDK_INT,
            resources.configuration.locales[0].language == "fr")
        val classic = evidence.family == EnetIdentity.Family.CLASSIC && evidence.reason == Evidence.Reason.CLASSIC
        previewReport(if (classic) org.json.JSONObject(data)
            .put("summary", getString(R.string.classic_summary)).toString(2) else data)
    }

    protected fun exportReference(report: ProfileReport) {
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        previewReport(report.annotatedJson(version, Build.VERSION.SDK_INT,
            resources.configuration.locales[0].language == "fr"))
    }

    private fun previewReport(data: String) {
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
        releaseEthernet()
        pendingReport = null
        diagnosticWorker.shutdownNow()
        super.onDestroy()
    }
}
