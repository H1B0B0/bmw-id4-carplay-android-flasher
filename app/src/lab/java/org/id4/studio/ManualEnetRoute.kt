// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.Network
import android.net.RouteInfo
import android.os.Build
import java.net.Inet4Address

/** Revalidates the documented NBT static configuration for a user-entered gateway. */
internal object ManualEnetRoute {
    private const val PHONE = "169.254.250.250"
    private const val SUBNET = "169.254.0.0"
    private const val PREFIX_LENGTH = 16

    fun validLayout(
        cm: ConnectivityManager,
        network: Network,
        bound: EthernetSetup.Verified,
    ): Boolean = matchesLayout(cm, network, bound, target = null)

    fun verify(
        cm: ConnectivityManager,
        network: Network,
        target: Inet4Address,
        bound: EthernetSetup.Verified,
    ): Boolean {
        if (!target.isLinkLocalAddress ||
            (target.address[2].toInt() and 0xff) !in 1..254 ||
            target.hostAddress == PHONE || target.hostAddress == Probe.HOST
        ) return false
        return matchesLayout(cm, network, bound, target)
    }

    @Suppress("DEPRECATION")
    private fun matchesLayout(
        cm: ConnectivityManager,
        network: Network,
        bound: EthernetSetup.Verified,
        target: Inet4Address?,
    ): Boolean {
        if (!bound.manualOnly) return false
        return try {
            if (!EthernetSetup.matches(cm, network, bound)) return false
            val link = cm.getLinkProperties(network) ?: return false
            val interfaceName = link.interfaceName?.takeIf { it.isNotBlank() } ?: return false
            val local = link.linkAddresses.singleOrNull { it.address is Inet4Address } ?: return false
            if (local.address.hostAddress != PHONE || local.prefixLength != PREFIX_LENGTH) return false
            if (target != null && cm.allNetworks.any { other ->
                    other != network && cm.getLinkProperties(other)
                        ?.linkAddresses?.any { it.address == target } == true
                }) return false

            val routes = link.routes.filter { it.destination.address is Inet4Address }
            if (routes.size != 2 || routes.any {
                    it.`interface` != interfaceName ||
                        (Build.VERSION.SDK_INT >= 33 && it.type != RouteInfo.RTN_UNICAST)
                }) return false

            val direct = routes.singleOrNull {
                !it.hasGateway() && it.destination.prefixLength == PREFIX_LENGTH &&
                    it.destination.address.hostAddress == SUBNET
            } ?: return false
            val default = routes.singleOrNull { it.isDefaultRoute } ?: return false
            (target == null || direct.destination.contains(target)) &&
                default.gateway?.hostAddress == Probe.HOST &&
                EthernetSetup.matches(cm, network, bound)
        } catch (_: RuntimeException) {
            false
        }
    }
}
