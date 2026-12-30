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
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Assert.*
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
class ManualEnetRouteTest {
    private val cm get() = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
    private val manager get() = shadowOf(cm)
    private val gateway = ipv4("169.254.20.21")

    @Before fun clearNetworks() {
        manager.clearAllNetworks()
    }

    @Test fun permitsExplicitDirectTargetOnLocallyVerifiedStaticNbtLink() {
        val selected = addNetwork(41)
        var binds = 0
        val check = EthernetSetup.inspectSelected(cm, selected) { network, ip ->
            assertEquals(selected, network)
            assertEquals(ipv4(PHONE), ip)
            binds++
        }
        assertEquals(1, binds)
        assertEquals(R.string.link_nbt_default, check.message)
        assertEquals(R.string.bad_link, check.issue)
        assertEquals(R.string.link_bound, check.localBind)
        val bound = requireNotNull(check.verified)
        assertTrue(bound.manualOnly)
        assertTrue(ManualEnetRoute.verify(cm, selected, gateway, bound))
    }

    @Test fun rejectsHeadUnitPhoneAndAddressesOutsideTheDiagnosticRange() {
        val selected = addNetwork(41)
        val bound = bound(selected)
        for (address in listOf(Probe.HOST, PHONE, "169.254.0.80", "169.254.255.10", "192.168.10.1")) {
            assertFalse(address, ManualEnetRoute.verify(cm, selected, ipv4(address), bound))
        }
    }

    @Test fun refusesMoreSpecificDirectOrIndirectRouteEvenIfPresentAtBindTime() {
        for (nextHop in listOf(null, "169.254.20.1")) {
            manager.clearAllNetworks()
            val link = properties().apply {
                addRoute(route("169.254.20.0", 24, nextHop))
            }
            val selected = addNetwork(41, link = link)
            val check = EthernetSetup.inspectSelected(cm, selected) { _, _ -> }
            // Either stage may reject the ambiguous table before any connection.
            check.verified?.let { assertFalse(ManualEnetRoute.verify(cm, selected, gateway, it)) }
            assertNotNull(check.issue)
        }
    }

    @Test fun rejectsRouteMutationAfterTheLocalBind() {
        val selected = addNetwork(41)
        val bound = bound(selected)
        manager.setLinkProperties(selected, properties().apply {
            addRoute(route("169.254.20.21", 32))
        })
        assertFalse(ManualEnetRoute.verify(cm, selected, gateway, bound))
    }

    @Test fun rejectsSecondEthernetAndReplacementWithAnIdenticalRoute() {
        val selected = addNetwork(41)
        val bound = bound(selected)
        addNetwork(42)
        assertFalse(ManualEnetRoute.verify(cm, selected, gateway, bound))
        manager.clearAllNetworks()
        val replacement = addNetwork(42)
        assertFalse(ManualEnetRoute.verify(cm, replacement, gateway, bound))
    }

    @Test fun rejectsInternetValidationAndCaptivePortalAfterBind() {
        for (capability in listOf(NetworkCapabilities.NET_CAPABILITY_VALIDATED,
                NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
            manager.clearAllNetworks()
            val selected = addNetwork(41)
            val bound = bound(selected)
            val caps = capabilities(NetworkCapabilities.TRANSPORT_ETHERNET)
            shadowOf(caps).addCapability(capability)
            manager.setNetworkCapabilities(selected, caps)
            assertFalse(ManualEnetRoute.verify(cm, selected, gateway, bound))
        }
    }

    @Test fun rejectsPhoneOrTargetAddressAssignedOnAnotherInterface() {
        for (address in listOf(PHONE, requireNotNull(gateway.hostAddress))) {
            manager.clearAllNetworks()
            val selected = addNetwork(41)
            val bound = bound(selected)
            addNetwork(42, wifi = true, link = LinkProperties().apply {
                interfaceName = "fixture-wifi"
                setLinkAddresses(listOf(linkAddress(address)))
            })
            assertFalse(address, ManualEnetRoute.verify(cm, selected, gateway, bound))
        }
    }

    @Test fun rejectsFallbackDefaultRouteAndInterfaceChanges() {
        val selected = addNetwork(41)
        val bound = bound(selected)
        manager.setLinkProperties(selected, properties(defaultGateway = "169.254.20.1"))
        assertFalse(ManualEnetRoute.verify(cm, selected, gateway, bound))
        manager.setLinkProperties(selected, properties(interfaceId = "fixture-other"))
        assertFalse(ManualEnetRoute.verify(cm, selected, gateway, bound))
    }

    @Test fun failedBindAndQuickCheckCannotVerifyTheManualRoute() {
        val selected = addNetwork(41)
        val failed = EthernetSetup.inspectSelected(cm, selected) { _, _ -> throw IOException("bind") }
        assertNull(failed.verified)
        assertNotNull(failed.issue)
        val passive = EthernetSetup.inspect(cm) { _, _ -> }
        assertEquals(R.string.link_nbt_default, passive.message)
        assertEquals(R.string.bad_link, passive.issue)
        assertNull(passive.verified)
    }

    private fun bound(network: Network): EthernetSetup.Verified =
        requireNotNull(EthernetSetup.inspectSelected(cm, network) { _, _ -> }.verified)
            .also { assertTrue(it.manualOnly) }

    @Suppress("DEPRECATION")
    private fun addNetwork(id: Int, wifi: Boolean = false, link: LinkProperties = properties()): Network {
        val network = ShadowNetwork.newInstance(id)
        val type = if (wifi) ConnectivityManager.TYPE_WIFI else ConnectivityManager.TYPE_ETHERNET
        val transport = if (wifi) NetworkCapabilities.TRANSPORT_WIFI else NetworkCapabilities.TRANSPORT_ETHERNET
        manager.addNetwork(network, ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, type, 0, true, true
        ))
        manager.setNetworkCapabilities(network, capabilities(transport))
        manager.setLinkProperties(network, link)
        return network
    }

    private fun capabilities(transport: Int) = ShadowNetworkCapabilities.newInstance().also { caps ->
        shadowOf(caps).addTransportType(transport)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    }

    private fun properties(defaultGateway: String = Probe.HOST, interfaceId: String = IFACE) =
        LinkProperties().apply {
            interfaceName = interfaceId
            setLinkAddresses(listOf(linkAddress(PHONE)))
            addRoute(route("169.254.0.0", 16, interfaceId = interfaceId))
            addRoute(route("0.0.0.0", 0, defaultGateway, interfaceId))
        }

    private fun linkAddress(ip: String) =
        LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
            .newInstance(ipv4(ip), 16)

    private fun route(ip: String, prefixLength: Int, gateway: String? = null, interfaceId: String = IFACE) =
        RouteInfo::class.java.getConstructor(IpPrefix::class.java, InetAddress::class.java, String::class.java)
            .newInstance(IpPrefix(ipv4(ip), prefixLength), gateway?.let(::ipv4), interfaceId)

    private fun ipv4(ip: String) =
        InetAddress.getByAddress(ip.split('.').map { it.toInt().toByte() }.toByteArray()) as Inet4Address

    private companion object {
        const val IFACE = "fixture-enet"
        const val PHONE = "169.254.250.250"
    }
}
