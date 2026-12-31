// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities.*
import android.net.RouteInfo
import android.os.Build
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketException
import org.id4.studio.LinkSummary.Detail

/** A passive snapshot of the Ethernet cable used for discovery. */
internal data class CableInterface(
    val name: String,
    val index: Int,
    val local: Inet4Address,
    val broadcast: Inet4Address,
    val network: Network?,
    val pinRequired: Boolean = network == null,
    // Part of the snapshot identity: a local check is never a discovery lease.
    val localOnly: Boolean = false,
) {
    init {
        require(network != null || pinRequired)
        require(!localOnly || (network != null && pinRequired))
    }

    fun accepts(address: InetAddress): Boolean =
        !localOnly && address is Inet4Address && isCableHost(address) && address != local &&
            address.address.take(3) == local.address.take(3)

    internal data class InterfaceState(
        val name: String,
        val index: Int,
        val up: Boolean,
        val loopback: Boolean,
        val virtual: Boolean,
        val addresses: List<Address>,
    )

    internal data class Address(val ip: InetAddress, val prefixLength: Int, val broadcast: Inet4Address?)

    private data class NetworkState(
        val name: String,
        val transport: Int,
        val capabilities: List<Int>,
        val addresses: Set<LinkAddress>,
        val routes: Set<RouteInfo>,
    )

    private data class Snapshot(
        val cable: CableInterface,
        val interfaces: Set<InterfaceState>,
        val networks: Map<Network, NetworkState>,
        val defaultNetwork: Network?,
        val boundNetwork: Network?,
    )

    companion object {
        private val ethernetName = Regex("eth[0-9]+")
        private val modemName = Regex("(?:r_|v4-)?rmnet_data[0-9]+")
        private const val PREFIX_LENGTH = 24

        fun inspect(cm: ConnectivityManager): CableInterface? = inspect(cm, ::readInterfaces)

        fun inspectWithReason(cm: ConnectivityManager, rejected: (Detail) -> Unit): CableInterface? =
            inspect(cm, ::readInterfaces, rejected)

        /** UI hints only. These observations cannot establish isolation. */
        fun privateCablePresent(): Boolean = privateCandidates().isNotEmpty()

        internal fun privateCandidate(): InterfaceState? = privateCandidates().singleOrNull()

        private fun privateCandidates(): List<InterfaceState> = try {
            readInterfaces().filter { device ->
                device.up && ethernetName.matches(device.name) &&
                    device.addresses.any { it.ip is Inet4Address && isCableHost(it.ip) }
            }
        } catch (_: SocketException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }

        internal fun inspect(cm: ConnectivityManager, read: () -> List<InterfaceState>): CableInterface? =
            inspect(cm, read) {}

        internal fun inspect(
            cm: ConnectivityManager, read: () -> List<InterfaceState>, rejected: (Detail) -> Unit,
        ): CableInterface? {
            var detail = Detail.ISOLATION
            val first = try {
                snapshot(cm, read()) { detail = it }
            } catch (_: SocketException) {
                null
            } catch (_: RuntimeException) {
                null
            }
            if (first == null) {
                rejected(detail)
                return null
            }
            val second = try {
                snapshot(cm, read()) {}
            } catch (_: SocketException) {
                null
            } catch (_: RuntimeException) {
                null
            }
            if (first == second) return first.cable
            rejected(Detail.CHANGED)
            return null
        }

        @Suppress("DEPRECATION")
        private fun snapshot(
            cm: ConnectivityManager, interfaces: List<InterfaceState>, rejected: (Detail) -> Unit,
        ): Snapshot? {
            fun reject(detail: Detail): Snapshot? = null.also { rejected(detail) }

            val up = interfaces.filter { it.up && !it.loopback }
            val ethernet = up.filter { ethernetName.matches(it.name) }
            if (ethernet.size > 1) return reject(Detail.CABLE_AMBIGUOUS)
            val device = ethernet.singleOrNull() ?: return reject(Detail.CABLE_ADDRESS)
            if (device.virtual || device.index <= 0) return reject(Detail.CABLE_ADDRESS)
            val address = device.addresses.singleOrNull { it.ip is Inet4Address }
                ?: return reject(Detail.CABLE_ADDRESS)
            val local = address.ip as Inet4Address
            val broadcast = withLastOctet(local, 255)
            if (!isCableHost(local) || address.prefixLength != PREFIX_LENGTH ||
                (address.broadcast != null && address.broadcast != broadcast)) return reject(Detail.CABLE_ADDRESS)

            val cablePrefix = IpPrefix(local, PREFIX_LENGTH)
            val other = up.filter { it != device && (isSystemInterface(it.name) || it.addresses.any { a -> isUsable(a.ip) }) }
            val observed = listOf(device) + other
            if (observed.map { it.name }.toSet().size != observed.size ||
                observed.map { it.index }.toSet().size != observed.size ||
                other.any { !isSystemInterface(it.name) || it.index <= 0 }) return reject(Detail.OTHER_INTERFACE)
            for (interfaceState in other) {
                for (otherAddress in interfaceState.addresses.filter { it.ip is Inet4Address && isUsable(it.ip) }) {
                    if (otherAddress.prefixLength !in 1..32) return reject(Detail.OTHER_INTERFACE)
                    if (overlaps(cablePrefix, IpPrefix(otherAddress.ip, otherAddress.prefixLength))) {
                        return reject(Detail.OVERLAP)
                    }
                }
            }

            var ethernetNetwork: Network? = null
            var localOnly = false
            val networks = mutableMapOf<Network, NetworkState>()
            for (network in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(network) ?: return reject(Detail.NET_METADATA)
                val link = cm.getLinkProperties(network) ?: return reject(Detail.NET_METADATA)
                val name = link.interfaceName ?: return reject(Detail.NET_METADATA)
                val transports = (0 until Long.SIZE_BITS).filter(caps::hasTransport)
                if (!caps.hasCapability(NET_CAPABILITY_NOT_VPN)) return reject(Detail.NET_VPN)
                if (transports.size != 1) return reject(Detail.NET_TRANSPORT)
                if (network in networks || networks.values.any { it.name == name }) {
                    return reject(Detail.NET_DUPLICATE)
                }
                when (transports.single()) {
                    TRANSPORT_ETHERNET -> {
                        if (ethernetNetwork != null || name != device.name) return reject(Detail.CABLE_AMBIGUOUS)
                        val validated = caps.hasCapability(NET_CAPABILITY_VALIDATED)
                        val portal = caps.hasCapability(NET_CAPABILITY_CAPTIVE_PORTAL)
                        if (portal) return reject(if (validated) Detail.NET_ETH_BOTH else Detail.NET_ETH_CAPTIVE_PORTAL)
                        if (validated && caps.hasCapability(NET_CAPABILITY_INTERNET)) return reject(Detail.NET_ETH_VALIDATED)
                        // VALIDATED without INTERNET is not a route verdict. Only allow
                        // the pinned, zero-packet local check on this network.
                        localOnly = validated
                        val linkAddress = link.linkAddresses.singleOrNull { it.address is Inet4Address }
                        if (linkAddress?.address != local || linkAddress.prefixLength != PREFIX_LENGTH) {
                            return reject(Detail.CABLE_ADDRESS)
                        }
                        if (!hasCableRoute(link, name, cablePrefix)) return reject(Detail.CABLE_ROUTE)
                        ethernetNetwork = network
                    }
                    TRANSPORT_CELLULAR -> {
                        if (!modemName.matches(name)) return reject(Detail.NET_MODEM)
                        val linkAddresses = link.linkAddresses.filter { it.address is Inet4Address && isUsable(it.address) }
                        if (linkAddresses.size > 1 || linkAddresses.any { it.prefixLength !in 1..32 }) {
                            return reject(Detail.NET_MOBILE_ADDRESS)
                        }
                        if (linkAddresses.any { overlaps(cablePrefix, IpPrefix(it.address, it.prefixLength)) } ||
                            link.routes.any { it.destination.prefixLength != 0 && overlaps(cablePrefix, it.destination) }) {
                            return reject(Detail.OVERLAP)
                        }
                        val osAddresses = other.singleOrNull { it.name == name }?.addresses.orEmpty()
                            .filter { it.ip is Inet4Address && isUsable(it.ip) }
                        if (osAddresses.isNotEmpty() &&
                            (osAddresses.size != 1 || linkAddresses.size != 1 ||
                                linkAddresses.single().address != osAddresses.single().ip ||
                                linkAddresses.single().prefixLength != osAddresses.single().prefixLength)) {
                            return reject(Detail.NET_MOBILE_MISMATCH)
                        }
                        if (link.routes.any { it.`interface` != name }) return reject(Detail.NET_MOBILE_ROUTE)
                    }
                    else -> return reject(Detail.NET_TRANSPORT)
                }
                networks[network] = NetworkState(name, transports.single(), (0 until Long.SIZE_BITS).filter(caps::hasCapability),
                    link.linkAddresses.toSet(), link.routes.toSet())
            }

            val default = cm.activeNetwork
            val bound = cm.boundNetworkForProcess
            if (bound != null && bound != ethernetNetwork) return reject(Detail.NET_BOUND)
            if (default != null && default !in networks) return reject(Detail.NET_DEFAULT)
            // A tethering downstream often has no Network, even in airplane mode.
            // A source address alone never proves which interface the kernel will use.
            val pinRequired = localOnly || ethernetNetwork == null || other.isNotEmpty() ||
                networks.keys.any { it != ethernetNetwork } || address.broadcast == null
            val cable = CableInterface(device.name, device.index, local, broadcast, ethernetNetwork, pinRequired, localOnly)
            return Snapshot(cable, observed.toSet(), networks, default, bound)
        }

        private fun hasCableRoute(link: LinkProperties, name: String, cable: IpPrefix): Boolean {
            val routes = link.routes
            if (routes.any { it.`interface` != name || it.hasGateway() || it.destination.prefixLength == 0 ||
                    (Build.VERSION.SDK_INT >= 33 && it.type != RouteInfo.RTN_UNICAST) }) return false
            val direct = routes.singleOrNull { it.destination.address is Inet4Address } ?: return false
            return direct.destination == cable
        }

        private fun isSystemInterface(name: String): Boolean = name == "dummy0" || modemName.matches(name)

        private fun overlaps(cable: IpPrefix, other: IpPrefix): Boolean =
            other.address is Inet4Address && (cable.contains(other.address) || other.contains(cable.address))

        private fun readInterfaces(): List<InterfaceState> =
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().map { device ->
                InterfaceState(device.name, device.index, device.isUp, device.isLoopback, device.isVirtual,
                    device.interfaceAddresses.map {
                        Address(it.address, it.networkPrefixLength.toInt(), it.broadcast as? Inet4Address)
                    })
            }

        internal fun isCableHost(ip: Inet4Address): Boolean = GatewayDiscovery.isCableHost(ip)

        private fun isUsable(ip: InetAddress): Boolean =
            !ip.isAnyLocalAddress && !ip.isLoopbackAddress && !ip.isMulticastAddress &&
                !(ip is Inet6Address && ip.isLinkLocalAddress)

        private fun withLastOctet(ip: Inet4Address, last: Int): Inet4Address =
            InetAddress.getByAddress(ip.address.apply { this[3] = last.toByte() }) as Inet4Address
    }
}
