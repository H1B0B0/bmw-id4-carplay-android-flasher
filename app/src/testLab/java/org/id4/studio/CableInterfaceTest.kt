// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities.*
import android.net.NetworkInfo
import android.net.RouteInfo
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketException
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
@Suppress("DEPRECATION")
class CableInterfaceTest {
    private val cm get() = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
    private val manager get() = shadowOf(cm)
    private val local = ipv4("192.168.9.14")
    private val broadcast = ipv4("192.168.9.255")
    private val assigned = CableInterface.Address(local, 24, broadcast)
    private val cable = CableInterface.InterfaceState("eth3", 4, true, false, false, listOf(assigned))

    @Before fun clearNetworks() {
        manager.clearAllNetworks()
        manager.setActiveNetworkInfo(null)
    }

    @Test fun permitsIsolatedOsCableAndOtherInterfacesWithNoUsableAddress() {
        val loopback = cable.copy(name = "lo", loopback = true)
        val down = cable.copy(name = "wlan0", up = false)
        val linkLocal = InetAddress.getByAddress(ByteArray(16).apply {
            this[0] = 0xfe.toByte()
            this[1] = 0x80.toByte()
            this[15] = 1
        })
        val linkLocalOnly = cable.copy(name = "wlan0",
            addresses = listOf(CableInterface.Address(linkLocal, 64, null)))
        assertEquals(CableInterface(cable.name, cable.index, local, broadcast, null),
            CableInterface.inspect(cm) { listOf(cable, loopback, down, linkLocalOnly) })
    }

    @Test fun acceptsOnlyOtherUnicastHostsInTheSameSubnet() {
        val selected = requireNotNull(CableInterface.inspect(cm) { listOf(cable) })
        for (host in listOf("192.168.9.1", "192.168.9.254")) assertTrue(host, selected.accepts(ipv4(host)))
        for (host in listOf("192.168.9.0", "192.168.9.14", "192.168.9.255", "192.168.8.15", "224.0.0.1")) {
            assertFalse(host, selected.accepts(ipv4(host)))
        }
        assertFalse(selected.accepts(InetAddress.getByAddress(ByteArray(16))))
    }

    @Test fun additionalPrivateRangesRequireTheSameIsolatedCableLayout() {
        for (prefix in listOf("10.4.42", "172.16.42", "172.31.42")) {
            clearNetworks()
            val local = ipv4("$prefix.3")
            val address = CableInterface.Address(local, 24, ipv4("$prefix.255"))
            val device = cable.copy(addresses = listOf(address))
            val selected = requireNotNull(CableInterface.inspect(cm) { listOf(device) })
            assertTrue(selected.accepts(ipv4("$prefix.254")))
            assertFalse(selected.accepts(ipv4("$prefix.0")))
            assertFalse(selected.accepts(ipv4("$prefix.255")))
            assertFalse(selected.accepts(ipv4("192.168.9.4")))
            assertFalse(selected.accepts(ipv4("${prefix.substringBeforeLast('.')}.43.4")))
            assertNull(CableInterface.inspect(cm) { listOf(device, cable.copy(name = "wlan0")) })
            assertNull(CableInterface.inspect(cm) {
                listOf(device.copy(addresses = listOf(address.copy(prefixLength = 16))))
            })

            val direct = route("$prefix.0", 24)
            val network = addEthernet(link = properties(ip = local, routes = listOf(direct)))
            assertEquals(network, CableInterface.inspect(cm) { listOf(device) }?.network)
            manager.setLinkProperties(network, properties(ip = local, routes = listOf(
                direct, route("0.0.0.0", 0, gateway = "$prefix.1"))))
            assertNull(CableInterface.inspect(cm) { listOf(device) })
        }
    }

    @Test fun rejectsIncompleteOrAmbiguousOsConfiguration() {
        for (device in listOf(cable.copy(up = false), cable.copy(virtual = true), cable.copy(index = 0),
                cable.copy(name = "wlan0"), cable.copy(addresses = listOf(assigned.copy(prefixLength = 16))),
                cable.copy(addresses = listOf(assigned.copy(ip = ipv4("169.254.9.14")))),
                cable.copy(addresses = listOf(assigned.copy(broadcast = ipv4("192.168.8.255")))),
                cable.copy(addresses = listOf(assigned, assigned.copy(ip = ipv4("192.168.9.15")))))) {
            assertNull(CableInterface.inspect(cm) { listOf(device) })
        }
        for (name in listOf("wlan0", "eth4", "rmnet0", "tun0")) {
            assertNull(CableInterface.inspect(cm) { listOf(cable, cable.copy(name = name, index = 5)) })
        }
        val ipv6 = InetAddress.getByAddress(byteArrayOf(0x20, 1) + ByteArray(14))
        val other = cable.copy(name = "tun0", index = 5, addresses = listOf(CableInterface.Address(ipv6, 64, null)))
        assertNull(CableInterface.inspect(cm) { listOf(cable, other) })
        assertNull(CableInterface.inspect(cm) { throw SocketException("fixture") })
        var index = cable.index
        assertNull(CableInterface.inspect(cm) { listOf(cable.copy(index = index++)) })
    }

    @Test fun acceptsTheMatchingExposedEthernetEvenIfInternetIsDeclared() {
        val network = addEthernet(capabilities = intArrayOf(NET_CAPABILITY_INTERNET))
        assertEquals(network, CableInterface.inspect(cm) { listOf(cable) }?.network)
    }

    @Test fun rejectsAnotherAndroidNetworkEvenWhenOnlyTheCableHasAVisibleAddress() {
        addEthernet()
        manager.setActiveNetworkInfo(info(ConnectivityManager.TYPE_WIFI))
        assertNull(CableInterface.inspect(cm) { listOf(cable) })

        manager.clearAllNetworks()
        manager.setActiveNetworkInfo(info(ConnectivityManager.TYPE_MOBILE))
        assertNull(CableInterface.inspect(cm) { listOf(cable) })
    }

    @Test fun rejectsEthernetWithValidationCaptivePortalOrSharedTransports() {
        for (capability in listOf(NET_CAPABILITY_VALIDATED, NET_CAPABILITY_CAPTIVE_PORTAL)) {
            manager.clearAllNetworks()
            addEthernet(capabilities = intArrayOf(capability))
            assertNull(CableInterface.inspect(cm) { listOf(cable) })
        }
        for (transport in listOf(TRANSPORT_WIFI, TRANSPORT_CELLULAR, TRANSPORT_VPN)) {
            manager.clearAllNetworks()
            addEthernet(sharedTransport = transport)
            assertNull(CableInterface.inspect(cm) { listOf(cable) })
        }
    }

    @Test fun rejectsExposedNetworkWithInconsistentAddressesOrRoutes() {
        val validRoute = route("192.168.9.0", 24)
        for (link in listOf(
                properties(name = "eth4"), properties(ip = ipv4("192.168.9.11")), properties(prefix = 16),
                properties(routes = emptyList()), properties(routes = listOf(route("192.168.8.0", 24))),
                properties(routes = listOf(validRoute, route("0.0.0.0", 0))),
                properties(routes = listOf(validRoute, route("192.168.10.0", 24, "192.168.9.1"))),
                properties(routes = listOf(validRoute, route("192.168.9.17", 32))))) {
            manager.clearAllNetworks()
            addEthernet(link = link)
            assertNull(CableInterface.inspect(cm) { listOf(cable) })
        }
    }

    private fun addEthernet(
        capabilities: IntArray = intArrayOf(),
        sharedTransport: Int? = null,
        link: LinkProperties = properties(),
    ) = ShadowNetwork.newInstance(41).also { network ->
        manager.addNetwork(network, info(ConnectivityManager.TYPE_ETHERNET))
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(TRANSPORT_ETHERNET)
        shadowOf(caps).addCapability(NET_CAPABILITY_NOT_VPN)
        for (capability in capabilities) shadowOf(caps).addCapability(capability)
        if (sharedTransport != null) shadowOf(caps).addTransportType(sharedTransport)
        manager.setNetworkCapabilities(network, caps)
        manager.setLinkProperties(network, link)
    }

    private fun properties(name: String = cable.name, ip: Inet4Address = local, prefix: Int = 24,
                           routes: List<RouteInfo> = listOf(route("192.168.9.0", 24, name = name))) =
        LinkProperties().apply {
            interfaceName = name
            setLinkAddresses(listOf(LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
                .newInstance(ip, prefix)))
            routes.forEach(::addRoute)
        }

    private fun route(ip: String, prefix: Int, gateway: String? = null, name: String = cable.name) =
        RouteInfo::class.java.getConstructor(IpPrefix::class.java, InetAddress::class.java, String::class.java)
            .newInstance(IpPrefix(ipv4(ip), prefix), gateway?.let(::ipv4), name)

    private fun info(type: Int) = ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, 0, true, true)

    private fun ipv4(ip: String) =
        InetAddress.getByAddress(ip.split('.').map { it.toInt().toByte() }.toByteArray()) as Inet4Address
}
