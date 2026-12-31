// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities.*
import java.net.Inet4Address
import org.id4.studio.LinkSummary.*

/** Passive report data. It carries no address, network handle, or connection authorization. */
internal object LinkObservation {
    private val eth = Regex("eth[0-9]+")
    private val usb = Regex("usb[0-9]+")

    fun of(cm: ConnectivityManager, selected: Network?, detail: Detail): LinkSummary {
        val unknown = unknown(detail)
        return try {
            val network = selected ?: uniqueEthernet(cm) ?: return unknown
            if (!isEthernet(cm, network)) return unknown
            val link = cm.getLinkProperties(network)
            if (!isEthernet(cm, network) || (selected == null && uniqueEthernet(cm) != network)) return unknown
            val addresses = link?.linkAddresses.orEmpty().filter { it.address is Inet4Address }
            val address = addresses.singleOrNull()
            val range = when {
                addresses.isEmpty() -> Range.NONE
                address == null -> Range.MULTIPLE
                else -> rangeOf(address.address as Inet4Address)
            }
            LinkSummary(Transport.ETHERNET, ifaceOf(link?.interfaceName), range, address?.prefixLength, detail)
        } catch (_: RuntimeException) {
            unknown
        }
    }

    fun of(cable: CableInterface, detail: Detail): LinkSummary =
        LinkSummary(Transport.TETHER_CANDIDATE, ifaceOf(cable.name), rangeOf(cable.local), 24, detail)

    /** Refine a refusal only. Some Android devices name the cellular interface eth0. */
    @Suppress("DEPRECATION")
    fun rejected(cm: ConnectivityManager, candidate: CableInterface.InterfaceState?, detail: Detail): LinkSummary {
        val fallback = of(candidate, detail)
        if (candidate == null || fallback.transport != Transport.TETHER_CANDIDATE ||
            (detail != Detail.CABLE_ADDRESS && detail != Detail.NET_MODEM)) return fallback
        val local = candidate.addresses.singleOrNull { it.ip is Inet4Address } ?: return fallback
        return try {
            val (network, link) = cm.allNetworks.map { network ->
                network to (cm.getLinkProperties(network) ?: return fallback)
            }.singleOrNull { it.second.interfaceName == candidate.name } ?: return fallback
            val caps = cm.getNetworkCapabilities(network) ?: return fallback
            if (!caps.hasCapability(NET_CAPABILITY_NOT_VPN) ||
                (0 until Long.SIZE_BITS).singleOrNull(caps::hasTransport) != TRANSPORT_CELLULAR) return fallback
            val address = link.linkAddresses.singleOrNull { it.address is Inet4Address } ?: return fallback
            if (address.address != local.ip || cm.getLinkProperties(network) != link) return fallback
            // Report only a prefix on which Android and the kernel agree.
            LinkSummary(Transport.CELLULAR, Iface.ETH, fallback.range,
                fallback.prefix?.takeIf { it == address.prefixLength }, Detail.CELLULAR_INTERFACE)
        } catch (_: RuntimeException) {
            fallback
        }
    }

    fun of(candidate: CableInterface.InterfaceState?, detail: Detail): LinkSummary {
        if (candidate == null || !candidate.up || candidate.loopback || candidate.virtual ||
            candidate.index <= 0 || !eth.matches(candidate.name)) return unknown(detail)
        val addresses = candidate.addresses.mapNotNull { address ->
            (address.ip as? Inet4Address)?.let { rangeOf(it) to address.prefixLength }
        }
        if (addresses.none { it.first in privateRanges }) return unknown(detail)
        val address = addresses.singleOrNull()
        return LinkSummary(Transport.TETHER_CANDIDATE, Iface.ETH, address?.first ?: Range.MULTIPLE,
            address?.second?.takeIf { it in 0..32 }, detail)
    }

    private val privateRanges = setOf(Range.PRIVATE_192, Range.PRIVATE_172, Range.PRIVATE_10)

    private fun unknown(detail: Detail) = LinkSummary(Transport.UNKNOWN, Iface.UNKNOWN, Range.NONE, null, detail)

    @Suppress("DEPRECATION")
    private fun uniqueEthernet(cm: ConnectivityManager): Network? =
        cm.allNetworks.filter { isEthernet(cm, it) }.singleOrNull()

    private fun isEthernet(cm: ConnectivityManager, network: Network): Boolean {
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(TRANSPORT_ETHERNET) &&
            capabilities.hasCapability(NET_CAPABILITY_NOT_VPN) &&
            !capabilities.hasTransport(TRANSPORT_WIFI) &&
            !capabilities.hasTransport(TRANSPORT_CELLULAR) &&
            !capabilities.hasTransport(TRANSPORT_VPN)
    }

    private fun ifaceOf(name: String?): Iface = when {
        name.isNullOrEmpty() -> Iface.UNKNOWN
        eth.matches(name) -> Iface.ETH
        usb.matches(name) -> Iface.USB
        else -> Iface.OTHER
    }

    private fun rangeOf(ip: Inet4Address): Range {
        val first = ip.address[0].toInt() and 255
        val second = ip.address[1].toInt() and 255
        return when {
            ip.isLinkLocalAddress -> Range.LINK_LOCAL
            first == 192 && second == 168 -> Range.PRIVATE_192
            first == 172 && second in 16..31 -> Range.PRIVATE_172
            first == 10 -> Range.PRIVATE_10
            else -> Range.OTHER
        }
    }
}
