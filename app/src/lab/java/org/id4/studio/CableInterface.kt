// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities.*
import android.net.RouteInfo
import android.os.Build
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketException

/** A passive snapshot of a cable-only phone configuration. */
internal data class CableInterface(
    val name: String,
    val index: Int,
    val local: Inet4Address,
    val broadcast: Inet4Address,
    val network: Network?,
) {
    fun accepts(address: InetAddress): Boolean =
        address is Inet4Address && isCableHost(address) && address != local &&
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

    companion object {
        private val ethernetName = Regex("eth[0-9]+")
        private const val PREFIX_LENGTH = 24

        fun inspect(cm: ConnectivityManager): CableInterface? = inspect(cm, ::readInterfaces)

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

        internal fun inspect(cm: ConnectivityManager, read: () -> List<InterfaceState>): CableInterface? {
            return try {
                val first = snapshot(cm, read()) ?: return null
                first.takeIf { snapshot(cm, read()) == first }
            } catch (_: SocketException) {
                null
            } catch (_: RuntimeException) {
                null
            }
        }

        @Suppress("DEPRECATION")
        private fun snapshot(cm: ConnectivityManager, interfaces: List<InterfaceState>): CableInterface? {
            val active = interfaces.filter { device ->
                device.up && !device.loopback && device.addresses.any { isUsable(it.ip) }
            }
            val device = active.singleOrNull() ?: return null
            if (!ethernetName.matches(device.name) || device.virtual || device.index <= 0) return null
            val address = device.addresses.singleOrNull { it.ip is Inet4Address } ?: return null
            val local = address.ip as Inet4Address
            val broadcast = address.broadcast ?: return null
            if (!isCableHost(local) || address.prefixLength != PREFIX_LENGTH ||
                broadcast != withLastOctet(local, 255)) return null

            val networks = cm.allNetworks
            val default = cm.activeNetwork
            val bound = cm.boundNetworkForProcess
            if (networks.isEmpty()) {
                return if (default == null && bound == null) {
                    CableInterface(device.name, device.index, local, broadcast, null)
                } else null
            }
            val network = networks.singleOrNull() ?: return null
            if ((default != null && default != network) || (bound != null && bound != network)) return null
            if (!matchesNetwork(cm, network, device.name, local)) return null
            return CableInterface(device.name, device.index, local, broadcast, network)
        }

        private fun matchesNetwork(cm: ConnectivityManager, network: Network, name: String, local: Inet4Address): Boolean {
            val caps = cm.getNetworkCapabilities(network) ?: return false
            if (!caps.hasTransport(TRANSPORT_ETHERNET) || caps.hasTransport(TRANSPORT_WIFI) ||
                caps.hasTransport(TRANSPORT_CELLULAR) || caps.hasTransport(TRANSPORT_VPN) ||
                !caps.hasCapability(NET_CAPABILITY_NOT_VPN) ||
                caps.hasCapability(NET_CAPABILITY_VALIDATED) || caps.hasCapability(NET_CAPABILITY_CAPTIVE_PORTAL)) return false
            val link = cm.getLinkProperties(network) ?: return false
            val address = link.linkAddresses.singleOrNull { it.address is Inet4Address } ?: return false
            if (link.interfaceName != name || address.address != local || address.prefixLength != PREFIX_LENGTH) return false

            val routes = link.routes
            if (routes.any { it.`interface` != name || it.hasGateway() || it.isDefaultRoute ||
                    (Build.VERSION.SDK_INT >= 33 && it.type != RouteInfo.RTN_UNICAST) }) return false
            val direct = routes.singleOrNull { it.destination.address is Inet4Address } ?: return false
            return direct.destination.prefixLength == PREFIX_LENGTH &&
                direct.destination.address == withLastOctet(local, 0)
        }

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

        private fun withLastOctet(ip: Inet4Address, last: Int): InetAddress =
            InetAddress.getByAddress(ip.address.apply { this[3] = last.toByte() })
    }
}
