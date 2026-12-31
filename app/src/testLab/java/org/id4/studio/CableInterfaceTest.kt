// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities.*
import android.net.NetworkInfo
import android.net.RouteInfo
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketException
import org.id4.studio.LinkSummary.Detail
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowConnectivityManager
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import org.robolectric.util.ReflectionHelpers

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
    private val validatedAddress = ipv4("10.44.23.7")
    private val validatedBroadcast = ipv4("10.44.23.255")
    private val validatedCable = interfaceWith("eth0", 5, "10.44.23.7", 24).copy(
        addresses = listOf(CableInterface.Address(validatedAddress, 24, validatedBroadcast)),
    )
    private val validatedRoute get() = route("10.44.23.0", 24, name = validatedCable.name)

    @Before fun clearNetworks() {
        cm.bindProcessToNetwork(null)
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
        assertTrue(selected.pinRequired)
        assertNull(selected.network)
        assertThrows(IllegalArgumentException::class.java) { selected.copy(pinRequired = false) }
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

    @Test
    @Config(shadows = [MissingDefaultNetwork::class])
    fun rejectsADefaultNetworkAbsentFromTheSnapshot() {
        addEthernet()
        assertTrue(cm.activeNetwork !in cm.allNetworks)
        assertRefused(Detail.NET_DEFAULT) { listOf(cable) }
    }

    @Implements(ConnectivityManager::class)
    class MissingDefaultNetwork : ShadowConnectivityManager() {
        @Implementation
        override fun getActiveNetwork(): Network = ShadowNetwork.newInstance(83)
    }

    @Test fun distinguishesValidationAndCaptivePortalOnPrivateEthernet() {
        val ethernet = interfaceWith("eth3", 4, "10.44.23.7", 24)
        val link = properties(ip = ipv4("10.44.23.7"), routes = listOf(route("10.44.23.0", 24)))
        for ((capabilities, detail) in listOf(
            intArrayOf(NET_CAPABILITY_INTERNET, NET_CAPABILITY_VALIDATED) to Detail.NET_ETH_VALIDATED,
            intArrayOf(NET_CAPABILITY_CAPTIVE_PORTAL) to Detail.NET_ETH_CAPTIVE_PORTAL,
            intArrayOf(NET_CAPABILITY_INTERNET, NET_CAPABILITY_CAPTIVE_PORTAL) to Detail.NET_ETH_CAPTIVE_PORTAL,
            intArrayOf(NET_CAPABILITY_VALIDATED, NET_CAPABILITY_CAPTIVE_PORTAL) to Detail.NET_ETH_BOTH,
            intArrayOf(NET_CAPABILITY_INTERNET, NET_CAPABILITY_VALIDATED, NET_CAPABILITY_CAPTIVE_PORTAL)
                to Detail.NET_ETH_BOTH,
        )) {
            manager.clearAllNetworks()
            addEthernet(capabilities = capabilities, link = link)
            assertRefused(detail) { listOf(ethernet) }
        }
    }

    @Test fun acceptsLocalValidatedEthernetOnlyWithMandatoryPinning() {
        val ethernet = addLocalValidatedEthernet()
        val caps = requireNotNull(cm.getNetworkCapabilities(ethernet))
        assertTrue(caps.hasCapability(NET_CAPABILITY_VALIDATED))
        assertTrue(caps.hasCapability(NET_CAPABILITY_NOT_VPN))
        assertFalse(caps.hasCapability(NET_CAPABILITY_INTERNET))
        assertFalse(caps.hasCapability(NET_CAPABILITY_CAPTIVE_PORTAL))

        assertEquals(
            CableInterface("eth0", 5, validatedAddress, validatedBroadcast, ethernet, pinRequired = true, localOnly = true),
            CableInterface.inspect(cm) { listOf(validatedCable) },
        )
    }

    @Test fun keepsThePinnedLocalEthernetWhenSeparateCellularIsDefault() {
        manager.setActiveNetworkInfo(info(ConnectivityManager.TYPE_MOBILE))
        val cellular = addCellular()
        assertEquals(cellular, cm.activeNetwork)
        val ethernet = addLocalValidatedEthernet()
        val modem = interfaceWith("rmnet_data0", 7, "172.29.4.18", 28)
        val selected = requireNotNull(CableInterface.inspect(cm) { listOf(validatedCable, modem) })

        assertEquals(ethernet, selected.network)
        assertTrue(selected.pinRequired)
        assertTrue(selected.localOnly)
        assertFalse(selected.accepts(ipv4("10.44.23.6")))
        assertFalse(selected.accepts(ipv4("172.29.4.17")))
    }

    @Test fun rejectsLocalValidatedEthernetWithUnprovenDirectRoute() {
        val ethernet = addLocalValidatedEthernet()
        val name = validatedCable.name
        val invalidRoutes = listOf(
            emptyList(),
            listOf(route("10.44.24.0", 24, name = name)),
            listOf(route("10.44.0.0", 16, name = name)),
            listOf(route("10.44.23.0", 24, "10.44.23.1", name)),
            listOf(validatedRoute, route("0.0.0.0", 0, name = name)),
            listOf(validatedRoute, route("0.0.0.0", 0, "10.44.23.1", name)),
            listOf(validatedRoute, route("10.44.23.8", 32, name = name)),
        )
        for (routes in invalidRoutes) {
            manager.setLinkProperties(ethernet, properties(name, validatedAddress, routes = routes))
            assertRefused(Detail.CABLE_ROUTE) { listOf(validatedCable) }
        }
        val foreignRoute = validatedProperties()
        ReflectionHelpers.setField(foreignRoute.routes.single(), "mInterface", "eth1")
        manager.setLinkProperties(ethernet, foreignRoute)
        assertRefused(Detail.CABLE_ROUTE) { listOf(validatedCable) }

        for (link in listOf(
            properties(name, ipv4("10.44.23.8"), routes = listOf(validatedRoute)),
            properties(name, validatedAddress, prefix = 16, routes = listOf(validatedRoute)),
        )) {
            manager.setLinkProperties(ethernet, link)
            assertRefused(Detail.CABLE_ADDRESS) { listOf(validatedCable) }
        }
    }

    @Test fun rejectsOverlappingRoutesAndAmbiguousEthernetForLocalValidation() {
        addLocalValidatedEthernet()
        val cellular = addCellular()
        val modemName = "rmnet_data0"
        val modemIp = ipv4("172.29.4.18")
        val modem = interfaceWith(modemName, 7, "172.29.4.18", 28)
        manager.setLinkProperties(cellular, properties(modemName, modemIp, 28,
            listOf(route("10.44.23.8", 32, name = modemName))))
        assertRefused(Detail.OVERLAP) { listOf(validatedCable, modem) }
        assertRefused(Detail.CABLE_AMBIGUOUS) {
            listOf(validatedCable, interfaceWith("eth1", 6, "10.44.24.7", 24))
        }
        manager.clearAllNetworks()
        addLocalValidatedEthernet()
        addEthernet(capabilities = intArrayOf(NET_CAPABILITY_VALIDATED), link = validatedProperties(), netId = 42)
        assertRefused(Detail.NET_DUPLICATE) { listOf(validatedCable) }
    }

    @Test fun rejectsLocalValidatedEthernetIfNotVpnCapabilityIsMissing() {
        val ethernet = addLocalValidatedEthernet()
        val caps = requireNotNull(cm.getNetworkCapabilities(ethernet))
        shadowOf(caps).removeCapability(NET_CAPABILITY_NOT_VPN)
        manager.setNetworkCapabilities(ethernet, caps)
        assertRefused(Detail.NET_VPN) { listOf(validatedCable) }
    }

    @Test fun rejectsLocalValidatedEthernetIfTheRouteChangesDuringInspection() {
        val ethernet = addLocalValidatedEthernet()
        var readings = 0
        assertRefused(Detail.CHANGED) {
            if (readings++ == 1) {
                manager.setLinkProperties(ethernet, properties(validatedCable.name, validatedAddress, routes = emptyList()))
            }
            listOf(validatedCable)
        }
        assertEquals(2, readings)
    }

    @Test fun rejectsEthernetWithSharedTransports() {
        for (transport in listOf(TRANSPORT_WIFI, TRANSPORT_CELLULAR, TRANSPORT_VPN, TRANSPORT_BLUETOOTH)) {
            manager.clearAllNetworks()
            addEthernet(sharedTransport = transport)
            assertRefused(Detail.NET_TRANSPORT) { listOf(cable) }
        }
    }

    @Test fun distinguishesMissingMetadataFromVpnAndUnavailableTransport() {
        val ethernet = addEthernet()
        manager.setLinkProperties(ethernet, LinkProperties())
        assertRefused(Detail.NET_METADATA) { listOf(cable) }
        manager.setLinkProperties(ethernet, properties())

        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(TRANSPORT_ETHERNET)
        shadowOf(caps).removeCapability(NET_CAPABILITY_NOT_VPN)
        manager.setNetworkCapabilities(ethernet, caps)
        assertRefused(Detail.NET_VPN) { listOf(cable) }

        for (transport in listOf(null, TRANSPORT_WIFI)) {
            val unsupported = ShadowNetworkCapabilities.newInstance()
            shadowOf(unsupported).addCapability(NET_CAPABILITY_NOT_VPN)
            if (transport != null) shadowOf(unsupported).addTransportType(transport)
            manager.setNetworkCapabilities(ethernet, unsupported)
            assertRefused(Detail.NET_TRANSPORT) { listOf(cable) }
        }
    }

    @Test fun rejectsDuplicatedNetworkInterfaceName() {
        addCellular()
        addCellular(netId = 32)
        assertRefused(Detail.NET_DUPLICATE, ::sharedDevices)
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

    @Test fun permitsDownstreamCableAlongsideSeparateMobileInternetWithMandatoryPinning() {
        manager.setActiveNetworkInfo(info(ConnectivityManager.TYPE_MOBILE))
        val cellular = addCellular()
        assertEquals(cellular, cm.activeNetwork)
        val mobileCaps = requireNotNull(cm.getNetworkCapabilities(cellular))
        assertTrue(mobileCaps.hasCapability(NET_CAPABILITY_INTERNET))
        assertTrue(mobileCaps.hasCapability(NET_CAPABILITY_VALIDATED))
        val devices = sharedDevices()
        val tether = devices.first()
        val selected = requireNotNull(CableInterface.inspect(cm) { devices })
        assertEquals(tether.name, selected.name)
        assertEquals(tether.index, selected.index)
        assertEquals(ipv4("10.91.42.23"), selected.local)
        assertEquals(ipv4("10.91.42.255"), selected.broadcast)
        assertNull(selected.network)
        assertTrue(selected.pinRequired)
        assertFalse(selected.accepts(ipv4("172.29.4.18")))

        val ethernet = addEthernet(link = properties(name = tether.name, ip = selected.local,
            routes = listOf(route("10.91.42.0", 24, name = tether.name))))
        val ethernetCaps = requireNotNull(cm.getNetworkCapabilities(ethernet))
        assertFalse(ethernetCaps.hasCapability(NET_CAPABILITY_VALIDATED))
        assertFalse(ethernetCaps.hasCapability(NET_CAPABILITY_CAPTIVE_PORTAL))
        val exposed = requireNotNull(CableInterface.inspect(cm) { devices })
        assertEquals(ethernet, exposed.network)
        assertTrue(exposed.pinRequired)
    }

    @Test fun permitsAirplaneModeWithDormantModemAndSystemInterfacesOnlyUnderPinning() {
        val devices = sharedDevices().map { device ->
            if (device.name.contains("rmnet")) device.copy(addresses = emptyList()) else device
        }
        val selected = requireNotNull(CableInterface.inspect(cm) { devices })
        assertNull(selected.network)
        assertTrue(selected.pinRequired)
        assertEquals(ipv4("10.91.42.255"), selected.broadcast)
    }

    @Test fun derivesMissingBroadcastOnlyWithPinAndRejectsAnInconsistentBroadcast() {
        val selected = requireNotNull(CableInterface.inspect(cm) {
            listOf(cable.copy(addresses = listOf(assigned.copy(broadcast = null))))
        })
        assertTrue(selected.pinRequired)
        assertEquals(broadcast, selected.broadcast)
        assertRefused(Detail.CABLE_ADDRESS) {
            listOf(cable.copy(addresses = listOf(assigned.copy(broadcast = ipv4("192.168.10.255")))),
                interfaceWith("rmnet_data0", 20, "172.29.4.18", 28))
        }
    }

    @Test fun rejectsIncompatibleInterfacesEvenWhenMobileInternetIsOtherwiseAllowed() {
        addCellular()
        val devices = sharedDevices()
        for (name in listOf("wlan0", "tun0", "rmnet0", "dummy1", "v4-rmnet-dummy")) {
            assertRefused(Detail.OTHER_INTERFACE) { devices + interfaceWith(name, 19, "172.29.7.23", 24) }
        }
        assertRefused(Detail.CABLE_AMBIGUOUS) {
            devices + interfaceWith("eth4", 19, "10.44.23.7", 24).copy(addresses = emptyList())
        }
        assertRefused(Detail.OVERLAP) {
            devices + interfaceWith("rmnet_data8", 19, "10.91.80.7", 16)
        }
    }

    @Test fun rejectsForeignProcessBindingAndOverlappingOrAmbiguousCellularNetworks() {
        val cellular = addCellular()
        assertTrue(cm.bindProcessToNetwork(cellular))
        assertRefused(Detail.NET_BOUND, ::sharedDevices)
        cm.bindProcessToNetwork(null)
        manager.setLinkProperties(cellular, properties("rmnet_data0", ipv4("172.29.4.18"), 28,
            listOf(route("10.91.42.0", 24, name = "rmnet_data0"))))
        assertRefused(Detail.OVERLAP, ::sharedDevices)
        manager.setLinkProperties(cellular, properties("rmnet_data0", ipv4("172.29.4.19"), 28, emptyList()))
        assertRefused(Detail.NET_MOBILE_MISMATCH, ::sharedDevices)
        manager.setLinkProperties(cellular, properties("wlan0", ipv4("172.29.4.18"), 28, emptyList()))
        assertRefused(Detail.NET_MODEM, ::sharedDevices)
    }

    @Test fun rejectsInvalidMobileAddressListsAndRoutes() {
        val cellular = addCellular()
        val modem = "rmnet_data0"
        val mobileIp = ipv4("172.29.4.18")
        manager.setLinkProperties(cellular, properties(modem, mobileIp, 0, emptyList()))
        assertRefused(Detail.NET_MOBILE_ADDRESS, ::sharedDevices)
        val multiple = properties(modem, mobileIp, 28, emptyList()).apply {
            setLinkAddresses(listOf(linkAddresses.single(), linkAddress(ipv4("172.29.4.19"), 28)))
        }
        manager.setLinkProperties(cellular, multiple)
        assertRefused(Detail.NET_MOBILE_ADDRESS, ::sharedDevices)
        val foreignRoute = route("0.0.0.0", 0, "172.29.4.17", modem)
        val link = properties(modem, mobileIp, 28, listOf(foreignRoute))
        // LinkProperties.addRoute normally enforces the interface. Simulate an inconsistent snapshot.
        ReflectionHelpers.setField(link.routes.single(), "mInterface", "rmnet_data1")
        manager.setLinkProperties(cellular, link)
        assertRefused(Detail.NET_MOBILE_ROUTE, ::sharedDevices)
    }

    @Test fun rejectsUnstableAdjacentNetworkOrTheAppearanceOfASecondCable() {
        val cellular = addCellular()
        val devices = sharedDevices()
        var readings = 0
        assertRefused(Detail.CHANGED) {
            if (readings++ == 1) {
                manager.setLinkProperties(cellular, properties("rmnet_data0", ipv4("172.29.4.18"), 28, emptyList()))
            }
            devices
        }
        readings = 0
        assertRefused(Detail.CHANGED) {
            if (readings++ == 0) devices else devices + interfaceWith("eth4", 19, "10.44.23.7", 24)
        }
    }

    @Test fun rejectsAnExposedDownstreamEthernetWithoutItsDirectRoute() {
        val devices = sharedDevices()
        val address = devices.first().addresses.single().ip as Inet4Address
        addCellular()
        addEthernet(link = properties(ip = address, routes = emptyList()))
        assertRefused(Detail.CABLE_ROUTE) { devices }
    }

    private fun assertRefused(detail: Detail, read: () -> List<CableInterface.InterfaceState>) {
        val reasons = mutableListOf<Detail>()
        assertNull(CableInterface.inspect(cm, read) { reasons += it })
        assertEquals(listOf(detail), reasons)
    }

    private fun sharedDevices() = listOf(
        interfaceWith("eth3", 4, "10.91.42.23", 24).let { adapter ->
            adapter.copy(addresses = adapter.addresses.map { it.copy(broadcast = null) })
        },
        interfaceWith("lo", 1, "127.0.0.1", 8).copy(loopback = true),
        interfaceWith("rmnet_data0", 7, "172.29.4.18", 28),
        interfaceWith("r_rmnet_data1", 8, "172.29.5.7", 32),
        interfaceWith("v4-rmnet_data0", 17, "192.0.0.4", 32).copy(virtual = true),
        interfaceWith("dummy0", 21, "192.0.2.1", 32),
    )

    private fun interfaceWith(name: String, index: Int, address: String, prefix: Int) =
        CableInterface.InterfaceState(name, index, true, false, false,
            listOf(CableInterface.Address(ipv4(address), prefix, null)))

    private fun addCellular(netId: Int = ConnectivityManager.TYPE_MOBILE) = ShadowNetwork.newInstance(netId).also { network ->
        manager.addNetwork(network, info(ConnectivityManager.TYPE_MOBILE))
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(TRANSPORT_CELLULAR)
        shadowOf(caps).addCapability(NET_CAPABILITY_NOT_VPN)
        shadowOf(caps).addCapability(NET_CAPABILITY_INTERNET)
        shadowOf(caps).addCapability(NET_CAPABILITY_VALIDATED)
        manager.setNetworkCapabilities(network, caps)
        manager.setLinkProperties(network, properties("rmnet_data0", ipv4("172.29.4.18"), 28,
            listOf(route("0.0.0.0", 0, "172.29.4.17", "rmnet_data0"))))
    }

    private fun addEthernet(
        capabilities: IntArray = intArrayOf(),
        sharedTransport: Int? = null,
        link: LinkProperties = properties(),
        netId: Int = 41,
    ) = ShadowNetwork.newInstance(netId).also { network ->
        manager.addNetwork(network, info(ConnectivityManager.TYPE_ETHERNET))
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(TRANSPORT_ETHERNET)
        shadowOf(caps).addCapability(NET_CAPABILITY_NOT_VPN)
        for (capability in capabilities) shadowOf(caps).addCapability(capability)
        if (sharedTransport != null) shadowOf(caps).addTransportType(sharedTransport)
        manager.setNetworkCapabilities(network, caps)
        manager.setLinkProperties(network, link)
    }

    private fun addLocalValidatedEthernet() =
        addEthernet(capabilities = intArrayOf(NET_CAPABILITY_VALIDATED), link = validatedProperties())

    private fun validatedProperties() =
        properties(validatedCable.name, validatedAddress, routes = listOf(validatedRoute))

    private fun properties(name: String = cable.name, ip: Inet4Address = local, prefix: Int = 24,
                           routes: List<RouteInfo> = listOf(route("192.168.9.0", 24, name = name))) =
        LinkProperties().apply {
            interfaceName = name
            setLinkAddresses(listOf(linkAddress(ip, prefix)))
            routes.forEach(::addRoute)
        }

    private fun linkAddress(ip: InetAddress, prefix: Int) =
        LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE).newInstance(ip, prefix)

    private fun route(ip: String, prefix: Int, gateway: String? = null, name: String = cable.name) =
        RouteInfo::class.java.getConstructor(IpPrefix::class.java, InetAddress::class.java, String::class.java)
            .newInstance(IpPrefix(ipv4(ip), prefix), gateway?.let(::ipv4), name)

    private fun info(type: Int) = ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, 0, true, true)

    private fun ipv4(ip: String) =
        InetAddress.getByAddress(ip.split('.').map { it.toInt().toByte() }.toByteArray()) as Inet4Address
}
