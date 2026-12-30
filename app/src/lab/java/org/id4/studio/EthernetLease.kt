// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.ConnectivityManager.NetworkCallback
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.RouteInfo
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address

/** One user-requested Ethernet session, owned by a single screen on the main thread. */
internal class EthernetLease(
    private val requestNetwork: (NetworkRequest, NetworkCallback, Handler, Int) -> Unit,
    private val releaseNetwork: (NetworkCallback) -> Unit,
    private val changed: (State) -> Unit,
) : AutoCloseable {
    constructor(cm: ConnectivityManager, changed: (State) -> Unit) :
        this(cm::requestNetwork, cm::unregisterNetworkCallback, changed)

    enum class State { REQUESTING, AVAILABLE, CHANGED, TIMEOUT, REFUSED, LOST, RELEASED }

    // Keep only fields used to decide whether this dedicated link is still usable.
    // Android may repeat callbacks or change unrelated information such as signal strength.
    private data class Link(
        val name: String?,
        val ipv4: Set<Pair<Inet4Address, Int>>,
        val routes: Set<RouteInfo>,
    )

    private var started = false
    private var callback: NetworkCallback? = null
    var network: Network? = null
        private set
    @Volatile var revision = 0L
        private set
    val active: Boolean get() = callback != null

    fun start() {
        requireMainThread()
        if (started) return
        started = true
        val listener = object : NetworkCallback() {
            private var lastLink: Link? = null
            private var lastCapabilities: List<Boolean>? = null

            override fun onAvailable(candidate: Network) {
                if (callback != this) return
                val current = network
                if (current == null) {
                    network = candidate
                    changed(State.AVAILABLE)
                } else if (current != candidate) {
                    finish(State.LOST)
                }
            }

            override fun onLost(lost: Network) {
                if (callback == this && network == lost) finish(State.LOST)
            }

            override fun onLinkPropertiesChanged(candidate: Network, properties: LinkProperties) {
                if (callback !== this || candidate != network) return
                val link = Link(properties.interfaceName, properties.linkAddresses.mapNotNull {
                    val ip = it.address as? Inet4Address ?: return@mapNotNull null
                    ip to it.prefixLength
                }.toSet(), properties.routes.toSet())
                if (lastLink == link) return
                lastLink = link
                revision++
                changed(State.CHANGED)
            }

            override fun onCapabilitiesChanged(candidate: Network, capabilities: NetworkCapabilities) {
                if (callback !== this || candidate != network) return
                val flags = with(capabilities) {
                    listOf(hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
                        hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                        hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                        hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                        hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),
                        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                        hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL))
                }
                if (lastCapabilities == flags) return
                lastCapabilities = flags
                revision++
                changed(State.CHANGED)
            }

            override fun onBlockedStatusChanged(candidate: Network, blocked: Boolean) {
                if (callback === this && candidate == network && blocked) finish(State.LOST)
            }

            override fun onUnavailable() {
                if (callback == this && network == null) finish(State.TIMEOUT)
            }
        }
        callback = listener
        try {
            val request = NetworkRequest.Builder()
                .clearCapabilities()
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_TRUSTED)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
                .build()
            requestNetwork(request, listener, Handler(Looper.getMainLooper()), TIMEOUT_MS)
        } catch (_: RuntimeException) {
            finish(State.REFUSED)
            return
        }
        // Android delivers the network callbacks through the main handler after this call returns.
        changed(State.REQUESTING)
    }

    override fun close() {
        requireMainThread()
        started = true
        finish(State.RELEASED)
    }

    private fun finish(state: State) {
        val listener = callback ?: return
        callback = null
        revision++
        network = null
        try {
            releaseNetwork(listener)
        } catch (_: IllegalArgumentException) {
            // A rejected or expired request can already be unregistered by Android.
        } catch (_: SecurityException) {
            // The caller can lose access to the connectivity service during release.
        }
        changed(state)
    }

    private fun requireMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper())
    }

    private companion object {
        const val TIMEOUT_MS = 25_000
    }
}
