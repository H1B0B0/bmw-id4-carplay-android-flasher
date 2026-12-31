// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities.*
import android.net.RouteInfo
import android.os.Build
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket

/** Passive setup and a local-only bind. No remote endpoint or process-wide network selection. */
internal object EthernetSetup {
    // Kept only for the current local check. A rejected direct link is never a route.
    data class RejectedAddress(val network: Network, val name: String?, val ip: Inet4Address, val prefix: Int) {
        fun matches(cable: CableInterface) = prefix == 24 && CableInterface.isCableHost(ip) &&
            cable.network == network && cable.name == name && cable.local == ip
    }

    data class Check(val message: Int, val localBind: Int? = null, val verified: Verified? = null,
                     val rejected: RejectedAddress? = null) {
        val issue: Int? get() = when (message) {
            R.string.no_adapter -> R.string.no_adapter
            R.string.link_no_ip, R.string.link_wrong_ip, R.string.link_prefix -> R.string.no_ip
            R.string.link_ready -> null
            else -> R.string.bad_link
        }
    }

    internal data class Snapshot(
        val ip: Inet4Address,
        val interfaceName: String?,
        val routes: Set<RouteInfo>,
        val message: Int,
        val internetDeclared: Boolean,
    )

    /** The selected network and its link properties after a successful local bind. */
    class Verified internal constructor(private val network: Network, snapshot: Snapshot) {
        private val bound = snapshot.copy(routes = snapshot.routes.toSet())
        val manualOnly: Boolean get() = bound.message == R.string.link_nbt_default

        init {
            require(bound.message == R.string.link_ready || manualOnly)
        }

        internal fun matches(cm: ConnectivityManager, candidate: Network): Boolean =
            candidate == network && snapshot(cm, candidate) == bound
    }

    /** Check the current link without waiting, binding or choosing another interface. */
    fun matches(cm: ConnectivityManager, network: Network, verified: Verified): Boolean = try {
        verified.matches(cm, network)
    } catch (_: LinkIssue) {
        false
    } catch (_: RuntimeException) {
        false
    }

    @Suppress("DEPRECATION")
    private fun wired(cm: ConnectivityManager) = cm.allNetworks.filter {
        cm.getNetworkCapabilities(it)?.hasTransport(TRANSPORT_ETHERNET) == true
    }

    @Suppress("DEPRECATION")
    private fun snapshot(cm: ConnectivityManager, network: Network,
                         rejected: (RejectedAddress) -> Unit = {}): Snapshot {
        fun reject(reason: Int): Nothing = throw LinkIssue(reason)
        if (wired(cm).singleOrNull() != network) reject(R.string.bad_link)
        val caps = cm.getNetworkCapabilities(network) ?: reject(R.string.bad_link)
        if (!caps.hasTransport(TRANSPORT_ETHERNET) || !caps.hasCapability(NET_CAPABILITY_NOT_VPN) ||
            caps.hasTransport(TRANSPORT_WIFI) || caps.hasTransport(TRANSPORT_CELLULAR) ||
            caps.hasTransport(TRANSPORT_VPN)) reject(R.string.link_shared)
        val link = cm.getLinkProperties(network) ?: reject(R.string.link_no_ip)
        val addresses = link.linkAddresses.filter { it.address is Inet4Address }
        if (addresses.isEmpty()) reject(R.string.link_no_ip)
        val only = addresses.singleOrNull() ?: reject(R.string.link_shared)
        val ip = only.address as Inet4Address
        if (!ip.isLinkLocalAddress || (ip.address[2].toInt() and 255) !in 1..254) {
            rejected(RejectedAddress(network, link.interfaceName, ip, only.prefixLength))
            reject(R.string.link_wrong_ip)
        }
        if (only.prefixLength != 16) reject(R.string.link_prefix)
        if (ip.hostAddress == Probe.HOST) reject(R.string.link_conflict)
        if (cm.allNetworks.any { other ->
                other != network && cm.getLinkProperties(other)?.linkAddresses?.any { it.address == ip } == true
            }) reject(R.string.link_shared)
        val routes = link.routes.toSet()
        if (routes.none { !it.hasGateway() &&
                (Build.VERSION.SDK_INT < 33 || it.type == RouteInfo.RTN_UNICAST) &&
                it.destination.prefixLength == 16 &&
                it.destination.contains(ip) }) reject(R.string.link_route_missing)
        val indirect = routes.filter { it.hasGateway() || it.isDefaultRoute }
        val route = indirect.singleOrNull()
        val message = when {
            caps.hasCapability(NET_CAPABILITY_VALIDATED) || caps.hasCapability(NET_CAPABILITY_CAPTIVE_PORTAL) ->
                reject(R.string.link_shared)
            ip.hostAddress == "169.254.250.250" && route?.isDefaultRoute == true &&
                route.gateway?.hostAddress == Probe.HOST -> R.string.link_nbt_default
            indirect.isNotEmpty() -> reject(R.string.link_shared)
            caps.hasCapability(NET_CAPABILITY_INTERNET) -> R.string.link_internet_declared
            else -> R.string.link_ready
        }
        // Even a matching NBT settings example is not permission to discover or contact a vehicle.
        return Snapshot(ip, link.interfaceName, routes, message, caps.hasCapability(NET_CAPABILITY_INTERNET))
    }

    private fun bindLocal(network: Network, local: Inet4Address) {
        Socket().use { socket ->
            network.bindSocket(socket)
            socket.bind(InetSocketAddress(local, 0))
            if (!socket.isBound || socket.isConnected || socket.localAddress != local) {
                throw IOException("Local bind unavailable")
            }
        }
    }

    /** A remote action cannot wait for an adapter to appear or follow a replacement. */
    fun inspectNow(
        cm: ConnectivityManager,
        bind: (Network, Inet4Address) -> Unit = ::bindLocal,
    ): Check {
        return try {
            val networks = wired(cm)
            if (networks.isEmpty()) return Check(R.string.no_adapter)
            val network = networks.singleOrNull() ?: return Check(R.string.link_multi)
            checkLocal(cm, network, bind)
        } catch (issue: LinkIssue) {
            Check(issue.reason)
        }
    }

    /** Only explicit phone tests may wait for a newly attached adapter. */
    fun inspect(
        cm: ConnectivityManager,
        bind: (Network, Inet4Address) -> Unit = ::bindLocal
    ): Check {
        return try {
            if (wired(cm).size > 1) return Check(R.string.link_multi)
            val network = EthernetWait.settle(cm, waitForAdapter = true, timeoutMs = 3_000)
                ?: return Check(R.string.no_adapter)
            checkLocal(cm, network, bind)
        } catch (issue: LinkIssue) {
            Check(issue.reason)
        }
    }

    /** Check the requested interface only and keep the resulting socket unconnected. */
    fun inspectSelected(
        cm: ConnectivityManager,
        expected: Network,
        bind: (Network, Inet4Address) -> Unit = ::bindLocal,
    ): Check {
        return try {
            EthernetWait.settle(cm, waitForAdapter = true, timeoutMs = 3_000, expected = expected)
                ?: return Check(R.string.bad_link)
            checkLocal(cm, expected, bind, selected = true)
        } catch (issue: LinkIssue) {
            Check(issue.reason)
        }
    }

    private fun checkLocal(
        cm: ConnectivityManager,
        network: Network,
        bind: (Network, Inet4Address) -> Unit,
        selected: Boolean = false,
    ): Check {
        var rejected: RejectedAddress? = null
        val first = try {
            snapshot(cm, network) { rejected = it }
        } catch (issue: LinkIssue) {
            return Check(issue.reason, rejected = rejected)
        }
        val binding = try {
            bind(network, first.ip)
            R.string.link_bound
        } catch (_: IOException) {
            R.string.link_bind_failed
        } catch (_: SecurityException) {
            R.string.link_bind_failed
        }
        val after = try {
            snapshot(cm, network)
        } catch (_: LinkIssue) {
            return Check(R.string.bad_link)
        }
        if (first != after) return Check(R.string.bad_link)
        if (selected && after.message == R.string.link_nbt_default && binding == R.string.link_bound) {
            val reference = Verified(network, after)
            if (ManualEnetRoute.validLayout(cm, network, reference))
                return Check(after.message, binding, reference)
        }
        if (after.message != R.string.link_ready) return Check(after.message, binding)
        if (binding != R.string.link_bound) return Check(R.string.link_bind_failed)
        return Check(after.message, binding, Verified(network, after))
    }

    /** Explain a rejected diagnostic request without retrying it or opening a socket. */
    fun explain(cm: ConnectivityManager): Int? {
        return try {
            val networks = wired(cm)
            if (networks.isEmpty()) return R.string.no_adapter
            val only = networks.singleOrNull() ?: return R.string.link_multi
            snapshot(cm, only).message.takeUnless { it == R.string.link_ready }
        } catch (issue: LinkIssue) {
            issue.reason
        } catch (_: RuntimeException) {
            null
        }
    }
}
