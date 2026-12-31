// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities.*
import android.net.NetworkInfo
import java.net.Inet4Address
import java.net.InetAddress
import org.id4.studio.LinkSummary.*
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@Suppress("DEPRECATION")
class LinkObservationTest {
    private val cm get() = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
    private val manager get() = shadowOf(cm)
    private val detail = Detail.DIRECT_ONLY
    private val unknown = LinkSummary(Transport.UNKNOWN, Iface.UNKNOWN, Range.NONE, null, detail)
    private var netId = 40

    @Before fun clearNetworks() {
        manager.clearAllNetworks()
        manager.setActiveNetworkInfo(null)
    }

    @Test fun categorizesOnlyTheSelectedEthernetAddress() {
        val cases = listOf(
            Triple("169.254.9.14", 16, Range.LINK_LOCAL),
            Triple("192.168.9.14", 24, Range.PRIVATE_192),
            Triple("172.16.0.14", 24, Range.PRIVATE_172),
            Triple("172.31.0.14", 20, Range.PRIVATE_172),
            Triple("172.32.0.14", 28, Range.OTHER),
            Triple("10.0.0.14", 8, Range.PRIVATE_10),
            Triple("198.51.100.14", 24, Range.OTHER),
        )
        val network = addNetwork(TRANSPORT_ETHERNET, "usb41")
        for ((ip, prefix, range) in cases) {
            manager.setLinkProperties(network, link("usb41", address(ipv4(ip), prefix)))
            assertEquals(ip, LinkSummary(Transport.ETHERNET, Iface.USB, range, prefix, detail),
                LinkObservation.of(cm, network, detail))
        }
    }

    @Test fun doesNotUseNonEthernetOrSharedNetworkWhenExplicitlySelected() {
        val wanted = addNetwork(TRANSPORT_ETHERNET)
        for (transport in listOf(TRANSPORT_WIFI, TRANSPORT_CELLULAR, TRANSPORT_VPN)) {
            val other = addNetwork(transport)
            assertEquals(unknown, LinkObservation.of(cm, other, detail))
            val shared = addNetwork(TRANSPORT_ETHERNET, shared = transport)
            assertEquals(unknown, LinkObservation.of(cm, shared, detail))
        }
        val withoutNotVpn = addNetwork(TRANSPORT_ETHERNET, notVpn = false)
        assertEquals(unknown, LinkObservation.of(cm, withoutNotVpn, detail))
        assertEquals(LinkObservation.of(cm, wanted, detail), LinkObservation.of(cm, null, detail))
        assertEquals(unknown, LinkObservation.of(cm, ShadowNetwork.newInstance(499), detail))
    }

    @Test fun needsUniqueEthernetIfThereIsNoSelection() {
        assertEquals(unknown, LinkObservation.of(cm, null, detail))
        val first = addNetwork(TRANSPORT_ETHERNET)
        val second = addNetwork(TRANSPORT_ETHERNET, "enp9s0")
        assertEquals(unknown, LinkObservation.of(cm, null, detail))
        assertEquals(LinkSummary(Transport.ETHERNET, Iface.ETH, Range.PRIVATE_192, 24, detail),
            LinkObservation.of(cm, first, detail))
        assertEquals(Iface.OTHER, LinkObservation.of(cm, second, detail).iface)
    }

    @Test fun handlesMissingAndMultipleIpv4WithoutPublishingAPrefix() {
        val network = addNetwork(TRANSPORT_ETHERNET, null)
        val ipv6 = address(InetAddress.getByAddress(byteArrayOf(0x20, 1) + ByteArray(14)), 64)
        manager.setLinkProperties(network, link(null, ipv6))
        assertEquals(LinkSummary(Transport.ETHERNET, Iface.UNKNOWN, Range.NONE, null, detail),
            LinkObservation.of(cm, network, detail))
        manager.setLinkProperties(network, link("eth41", ipv6, address(ipv4("192.168.9.11"), 24),
            address(ipv4("10.0.0.14"), 8)))
        assertEquals(LinkSummary(Transport.ETHERNET, Iface.ETH, Range.MULTIPLE, null, detail),
            LinkObservation.of(cm, network, detail))
    }

    @Test fun recordsOnlyCategoriesForTheCheckedTetherCandidate() {
        val cable = CableInterface("eth41", 5, ipv4("192.168.9.14"), ipv4("192.168.9.255"), null)
        assertEquals(LinkSummary(Transport.TETHER_CANDIDATE, Iface.ETH, Range.PRIVATE_192, 24, Detail.READY),
            LinkObservation.of(cable, Detail.READY))
    }

    @Test fun reportsOnlyPrivateCandidatesFromAnUpPhysicalEthernetInterface() {
        val address = CableInterface.Address(ipv4("192.168.9.14"), 23, null)
        val device = CableInterface.InterfaceState("eth41", 5, true, false, false, listOf(address))
        assertEquals(LinkSummary(Transport.TETHER_CANDIDATE, Iface.ETH, Range.PRIVATE_192, 23, detail),
            LinkObservation.of(device, detail))
        assertEquals(LinkSummary(Transport.TETHER_CANDIDATE, Iface.ETH, Range.MULTIPLE, null, detail),
            LinkObservation.of(device.copy(addresses = listOf(address, address.copy(ip = ipv4("10.0.0.1")))), detail))
        for (invalid in listOf(null, device.copy(name = "wlan0"), device.copy(up = false),
                device.copy(loopback = true), device.copy(virtual = true), device.copy(index = 0),
                device.copy(addresses = listOf(address.copy(ip = ipv4("169.254.9.14")))))) {
            assertEquals(unknown, LinkObservation.of(invalid, detail))
        }
    }

    private fun addNetwork(
        transport: Int,
        name: String? = "eth41",
        shared: Int? = null,
        notVpn: Boolean = true,
    ): Network = ShadowNetwork.newInstance(++netId).also { network ->
        manager.addNetwork(network, ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_ETHERNET, 0, true, true))
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addTransportType(transport)
        if (shared != null) shadowOf(capabilities).addTransportType(shared)
        if (notVpn) shadowOf(capabilities).addCapability(NET_CAPABILITY_NOT_VPN)
        else shadowOf(capabilities).removeCapability(NET_CAPABILITY_NOT_VPN)
        manager.setNetworkCapabilities(network, capabilities)
        manager.setLinkProperties(network, link(name, address(ipv4("192.168.9.14"), 24)))
    }

    private fun link(name: String?, vararg addresses: LinkAddress) = LinkProperties().apply {
        interfaceName = name
        setLinkAddresses(addresses.toList())
    }

    private fun address(ip: InetAddress, prefix: Int) =
        LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE).newInstance(ip, prefix)

    private fun ipv4(ip: String) =
        InetAddress.getByAddress(ip.split('.').map { it.toInt().toByte() }.toByteArray()) as Inet4Address
}
