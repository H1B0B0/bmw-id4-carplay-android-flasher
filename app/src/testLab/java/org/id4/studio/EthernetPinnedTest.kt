// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.RouteInfo
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class EthernetPinnedTest {
    private val cm get() = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
    private val manager get() = shadowOf(cm)
    private val localIp = "169.254.250.250"

    @Before fun clearNetworks() {
        manager.clearAllNetworks()
    }

    @Test fun bindsOnlyTheRequestedEthernetNetworkWithAUsableLocalRoute() {
        val selected = addNetwork(41)
        var binds = 0
        val result = EthernetSetup.inspectSelected(cm, selected) { network, ip ->
            assertEquals(selected, network)
            assertEquals(localIp, ip.hostAddress)
            binds++
        }
        assertEquals(1, binds)
        assertEquals(R.string.link_ready, result.message)
        assertEquals(R.string.link_bound, result.localBind)
        assertNull(result.issue)
    }

    @Test fun refusesAReplacedNetworkEvenWithAnIdenticalAddress() {
        val selected = ShadowNetwork.newInstance(41)
        addNetwork(42)
        expectRefusal(selected, R.string.bad_link)
    }

    @Test fun refusesTwoEthernetNetworksBeforeBind() {
        val selected = addNetwork(41)
        addNetwork(42)
        expectRefusal(selected, R.string.bad_link)
    }

    @Test fun refusesAReplacementDuringBindEvenWithAnIdenticalAddress() {
        val selected = addNetwork(41)
        val result = EthernetSetup.inspectSelected(cm, selected) { _, _ ->
            manager.clearAllNetworks()
            addNetwork(42)
        }
        assertEquals(R.string.bad_link, result.message)
        assertNull(result.localBind)
    }

    @Test fun refusesMoreSpecificGatewayRouteAlongsideTheDirectRoute() {
        val link = properties()
        link.addRoute(route("169.254.199.99", 32, "169.254.2.1"))
        expectRefusal(addNetwork(41, link = link), R.string.link_shared)
    }

    @Test fun detectsAnAdditionalDirectRouteDuringBind() {
        val selected = addNetwork(41)
        val result = EthernetSetup.inspectSelected(cm, selected) { _, _ ->
            val updated = properties()
            updated.addRoute(route("169.254.32.0", 24))
            manager.setLinkProperties(selected, updated)
        }
        assertEquals(R.string.bad_link, result.message)
        assertNull(result.localBind)
    }

    @Test fun refusesSameAddressReportedOnAnotherInterface() {
        val selected = addNetwork(41)
        addNetwork(42, wifi = true)
        expectRefusal(selected, R.string.link_shared)
    }

    @Test fun refusesAnInterfaceWithTwoIpv4Addresses() {
        val link = properties()
        link.setLinkAddresses(listOf(linkAddress(localIp), linkAddress("169.254.2.8")))
        expectRefusal(addNetwork(41, link = link), R.string.link_shared)
    }

    @Test fun keepsTheUpstreamDefaultRouteAsInformationalOnly() {
        val link = properties()
        link.addRoute(route("0.0.0.0", 0, Probe.HOST))
        val selected = addNetwork(41, link = link)
        val result = EthernetSetup.inspectSelected(cm, selected) { _, _ -> }
        assertEquals(R.string.link_nbt_default, result.message)
        assertEquals(R.string.link_bound, result.localBind)
        assertEquals(R.string.bad_link, result.issue)
    }

    private fun expectRefusal(network: Network, message: Int) {
        val result = EthernetSetup.inspectSelected(cm, network) { _, _ ->
            error("Rejected interface must not be bound")
        }
        assertEquals(message, result.message)
        assertNotNull(result.issue)
        assertNull(result.localBind)
    }

    @Suppress("DEPRECATION")
    private fun addNetwork(id: Int, wifi: Boolean = false, link: LinkProperties = properties()): Network {
        val network = ShadowNetwork.newInstance(id)
        val type = if (wifi) ConnectivityManager.TYPE_WIFI else ConnectivityManager.TYPE_ETHERNET
        val transport = if (wifi) NetworkCapabilities.TRANSPORT_WIFI else NetworkCapabilities.TRANSPORT_ETHERNET
        manager.addNetwork(network, ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, type, 0, true, true
        ))
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(transport)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        manager.setNetworkCapabilities(network, caps)
        manager.setLinkProperties(network, link)
        return network
    }

    private fun properties() = LinkProperties().apply {
        interfaceName = "fixture"
        setLinkAddresses(listOf(linkAddress(localIp)))
        addRoute(route("169.254.0.0", 16))
    }

    private fun linkAddress(ip: String) =
        LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
            .newInstance(InetAddress.getByName(ip), 16)

    private fun route(ip: String, prefixLength: Int, gateway: String? = null) =
        RouteInfo::class.java.getConstructor(IpPrefix::class.java, InetAddress::class.java, String::class.java)
            .newInstance(IpPrefix(InetAddress.getByName(ip), prefixLength),
                gateway?.let { InetAddress.getByName(it) }, "fixture")
}
