// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.DialogInterface
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities.*
import android.net.NetworkInfo
import android.net.RouteInfo
import android.os.Looper
import android.system.ErrnoException
import android.system.OsConstants
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

/** Exercise both protocol parsers through the real launcher without ever sending a packet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CableScreenTest {
    private var subnet = byteArrayOf(192.toByte(), 168.toByte(), 9)
    private val phone get() = ipv4(8)
    private val peer get() = ipv4(13)
    private val cable get() = CableInterface("eth0", 8, phone, ipv4(255), null)
    private var current: CableInterface? = cable
    private var sends = 0
    private var connects = 0
    private var binds = 0
    private var model = "HU_NBT"
    private var noIdentity = false
    private var failPinAt = 0
    private var pinError: () -> Int? = { null }
    private var pinTime = 0L
    private var pins = 0
    private var noRoute = false
    private var routeLookups = 0
    private val transport = mutableListOf<String>()
    private val sent = ByteArrayOutputStream()

    // Exercise the real capability classifier, bind/pin sequence and report from the launcher.
    // Android network metadata and kernel/socket operations are synthetic.
    @Suppress("DEPRECATION")
    private fun Screen.validatedEthernet() {
        subnet = byteArrayOf(10, 77, 42)
        val cm = activity.getSystemService(ConnectivityManager::class.java)
        val manager = shadowOf(cm)
        manager.clearAllNetworks()
        manager.setActiveNetworkInfo(null)
        val network = ShadowNetwork.newInstance(41)
        manager.addNetwork(network, ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_ETHERNET, 0, true, true))
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).apply {
            addTransportType(TRANSPORT_ETHERNET)
            addCapability(NET_CAPABILITY_NOT_VPN)
            addCapability(NET_CAPABILITY_VALIDATED)
        }
        manager.setNetworkCapabilities(network, caps)
        manager.setLinkProperties(network, LinkProperties().apply {
            interfaceName = cable.name
            setLinkAddresses(listOf(LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
                .newInstance(phone, 24)))
            addRoute(RouteInfo::class.java.getConstructor(IpPrefix::class.java, InetAddress::class.java, String::class.java)
                .newInstance(IpPrefix(phone, 24), null, cable.name))
        })
        val state = CableInterface.InterfaceState(cable.name, cable.index, true, false, false,
            listOf(CableInterface.Address(phone, 24, cable.broadcast)))
        current = cable.copy(network = network, pinRequired = true, localOnly = true)
        activity.cablePort = CableSession(cm, { CableInterface.inspect(cm) { listOf(state) } },
            { Datagram() }, { Stream() }, ::pin, now = { pinTime }, pause = { pinTime += it })
    }

    @Test fun validatedLocalNetworkChecksRouteWithoutOfferingTrafficAndRoundTripsReport() = screen {
        validatedEthernet()
        tap(R.string.connect_cable)
        await(R.string.cable_local_verified)
        assertEquals(1, routeLookups)
        assertEquals(listOf("udp bind", "udp pin"), transport)
        assertNull(find(R.string.find_gateway))
        assertNull(find(R.string.enet_start))
        assertFalse(ShadowDialog.getLatestDialog()?.isShowing == true)
        assertEquals(0, sends + connects)
        tap(R.string.report)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val body = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        val json = org.json.JSONObject(body.substring(body.indexOf('{')))
        assertEquals("LOCAL_ROUTE_VERIFIED", json.getString("networkDetail"))
        assertEquals("ENET_UNKNOWN", json.getString("reason"))
        assertEquals("UNKNOWN", json.getString("type"))
        assertTrue(json.getBoolean("route"))
        assertFalse(json.getBoolean("installAllowed"))
        assertTrue(json.isNull("sshGreeting") && json.isNull("authenticated") && json.isNull("firmware"))
        assertFalse(body.contains(phone.hostAddress!!) || body.contains(cable.name))
        val report = ProfileReport.read(json.toString().byteInputStream())
        assertEquals(LinkSummary.Detail.LOCAL_ROUTE_VERIFIED, report.link?.detail)
        for ((key, value) in listOf("route" to false, "sshGreeting" to true, "ipv4Prefix" to 16,
            "networkTransport" to "CELLULAR", "reason" to "CLASSIC")) {
            val invalid = org.json.JSONObject(json.toString()).put(key, value)
            assertThrows(IllegalArgumentException::class.java) { ProfileReport.read(invalid.toString().byteInputStream()) }
        }
    }

    @Test fun validatedEthernetStillRequiresKernelPinning() = screen {
        validatedEthernet()
        failPinAt = 1
        tap(R.string.connect_cable)
        assertPinFailure()
        assertEquals(0, routeLookups + sends + connects)
    }

    @Test fun validatedEthernetRecoversAfterTransientPinFailuresLastingOverTwoSeconds() = screen {
        validatedEthernet()
        pinError = {
            when {
                pins == 1 -> OsConstants.EINTR
                pinTime < 2_500 -> OsConstants.EAGAIN
                else -> null
            }
        }
        tap(R.string.connect_cable)
        await(R.string.cable_local_verified)
        assertTrue(pinTime in 2_500L until 20_000L)
        assertTrue(pins > 2)
        assertEquals(1, routeLookups)
        assertLocalPinOutcome(LinkSummary.Detail.LOCAL_ROUTE_VERIFIED, route = true)
    }

    @Test fun validatedEthernetReportsPermanentPinDenialWithoutRetrying() = screen {
        validatedEthernet()
        pinError = { OsConstants.EPERM }
        tap(R.string.connect_cable)
        await(R.string.cable_pin_denied)
        assertEquals(1, pins)
        assertEquals(0L, pinTime)
        assertEquals(0, routeLookups)
        assertLocalPinOutcome(LinkSummary.Detail.PIN_DENIED, route = false)
    }

    @Test fun validatedEthernetStopsRetryingTransientPinFailuresAfterTwentySeconds() = screen {
        validatedEthernet()
        pinError = { OsConstants.EAGAIN }
        tap(R.string.connect_cable)
        await(R.string.cable_pin_timeout)
        assertTrue(pins > 1)
        assertEquals(20_000L, pinTime)
        assertEquals(0, routeLookups)
        assertLocalPinOutcome(LinkSummary.Detail.PIN_TIMEOUT, route = false)
    }

    @Test fun validatedEthernetCannotStartEitherRemoteOperation() = screen {
        validatedEthernet()
        val port = requireNotNull(activity.cablePort)
        val local = requireNotNull(current)
        val call = EthernetCall()
        try {
            assertThrows(LinkIssue::class.java) { port.discover(call, local) }
            assertThrows(LinkIssue::class.java) { port.identify(call, local, peer) }
            assertEquals(0, binds + sends + connects)
        } finally {
            call.close()
        }
    }

    @Test fun classicOverPrivateTenWithExplicitConsentAtBothSteps() = screen {
        subnet = byteArrayOf(10, 77, 42)
        current = cable
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        assertEquals(0, sends + connects)
        authorize(true)
        await(R.string.enet_start)
        assertEquals(1, sends)
        assertEquals(0, connects)
        tap(R.string.enet_start)
        await(R.string.report_classic)
        assertEquals(1, connects)
        assertEquals(11, sent.size())
        assertNotNull(find(R.string.review_profile))
    }

    @Test fun sharedPrivateTenPinsEachSocketAfterLocalBindAndHonorsBothConsents() = screen {
        sharedCable()
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        assertEquals(1, routeLookups)
        assertEquals(listOf("udp bind", "udp pin"), transport)
        authorize(false)
        assertEquals(listOf("udp bind", "udp pin"), transport)
        tap(R.string.find_gateway)
        authorize(true)
        await(R.string.enet_start)
        val discovery = listOf("udp bind", "udp pin", "udp bind", "udp pin", "udp send")
        assertEquals(discovery, transport)
        assertEquals(0, sent.size())
        tap(R.string.enet_start)
        await(R.string.report_classic)
        assertEquals(discovery + listOf("tcp bind", "tcp pin", "tcp connect"), transport)
        assertEquals(11, sent.size())
        assertNotNull(find(R.string.review_profile))
    }

    @Test fun failedPinDuringCheckStopsWithoutTrafficOrFallback() = screen {
        sharedCable()
        failPinAt = 1
        tap(R.string.connect_cable)
        assertPinFailure()
        assertEquals(0, routeLookups)
        assertEquals(listOf("udp bind", "udp pin"), transport)
    }

    @Test fun missingRouteAfterSuccessfulPinSendsNothing() = screen {
        sharedCable()
        noRoute = true
        tap(R.string.connect_cable)
        await(R.string.cable_route)
        assertEquals(1, routeLookups)
        assertEquals(listOf("udp bind", "udp pin"), transport)
        assertEquals(0, sends + connects)
        assertNull(find(R.string.find_gateway))
        assertNull(find(R.string.enet_start))
        tap(R.string.report)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val body = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        val json = org.json.JSONObject(body.substring(body.indexOf('{')))
        assertEquals("CABLE_ROUTE", json.getString("networkDetail"))
        assertFalse(json.getBoolean("route"))
        assertFalse(json.getBoolean("installAllowed"))
    }

    @Test fun failedPinDuringDiscoveryStopsBeforeSendWithoutFallback() = screen {
        sharedCable()
        failPinAt = 2
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        authorize(true)
        assertPinFailure(requireSubnet = true)
        assertEquals(listOf("udp bind", "udp pin", "udp bind", "udp pin"), transport)
    }

    @Test fun failedPinDuringIdentificationStopsBeforeConnectWithoutFallback() = screen {
        sharedCable()
        failPinAt = 3
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        authorize(true)
        await(R.string.enet_start)
        tap(R.string.enet_start)
        assertPinFailure(requireSubnet = true)
        assertEquals(listOf("udp bind", "udp pin", "udp bind", "udp pin", "udp send", "tcp bind", "tcp pin"),
            transport)
    }

    @Test fun exposingADifferentNetworkAfterDiscoveryRequiresANewCheckAndConsent() = screen {
        subnet = byteArrayOf(10, 77, 42)
        current = cable
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        authorize(true)
        await(R.string.enet_start)
        current = cable.copy(network = org.robolectric.shadows.ShadowNetwork.newInstance(88), pinRequired = false)
        tap(R.string.enet_start)
        await(R.string.cable_changed)
        assertNull(find(R.string.enet_start))
        assertNull(find(R.string.lease_start))
        assertEquals(listOf("udp bind", "udp pin", "udp bind", "udp pin", "udp send"), transport)
    }

    private fun sharedCable() {
        subnet = byteArrayOf(10, 77, 42)
        current = cable.copy(pinRequired = true)
    }

    private fun Screen.assertLocalPinOutcome(detail: LinkSummary.Detail, route: Boolean) {
        assertEquals(0, sends + connects)
        assertNull(find(R.string.find_gateway))
        assertNull(find(R.string.enet_start))
        assertNull(find(R.string.lease_start))
        assertFalse(ShadowDialog.getLatestDialog()?.isShowing == true)
        tap(R.string.report)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val body = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        val json = org.json.JSONObject(body.substring(body.indexOf('{')))
        assertEquals(detail.name, json.getString("networkDetail"))
        assertEquals(if (route) "ENET_UNKNOWN" else "ROUTE", json.getString("reason"))
        assertEquals(route, json.getBoolean("route"))
        assertFalse(json.getBoolean("installAllowed"))
    }

    private fun Screen.assertPinFailure(requireSubnet: Boolean = false) {
        await(R.string.cable_pin)
        assertNull(find(R.string.find_gateway))
        assertNull(find(R.string.enet_start))
        assertNull(find(R.string.review_profile))
        assertNull(find(R.string.lease_start))
        assertEquals(0, sent.size())
        tap(R.string.report)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val body = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        val json = org.json.JSONObject(body.substring(body.indexOf('{')))
        assertEquals("PIN_FAILED", json.getString("networkDetail"))
        assertEquals("UNKNOWN", json.getString("type"))
        assertFalse(json.getBoolean("installAllowed"))
        if (requireSubnet) {
            assertEquals("PRIVATE_10", json.getString("ipv4Range"))
            assertEquals(24, json.getInt("ipv4Prefix"))
        }
        for (marker in listOf(phone.hostAddress!!, peer.hostAddress!!, cable.name, "BMWVIN", "BMWMAC")) {
            assertFalse(body.contains(marker))
        }
    }

    @Test fun gatewayIsNotAHeadUnitWhenNoIdentityReturns() = screen {
        subnet = byteArrayOf(10, 77, 42)
        current = cable
        noIdentity = true
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        authorize(true)
        await(R.string.enet_start)
        tap(R.string.enet_start)
        await(R.string.cable_unreadable)
        assertEquals(1, sends)
        assertEquals(1, connects)
        assertNull(find(R.string.review_profile))
        assertNotNull(find(R.string.report))
        tap(R.string.report)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val body = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        val json = org.json.JSONObject(body.substring(body.indexOf('{')))
        assertEquals("UNREADABLE", json.getString("networkDetail"))
        assertEquals("PRIVATE_10", json.getString("ipv4Range"))
        assertEquals(24, json.getInt("ipv4Prefix"))
        assertEquals("UNKNOWN", json.getString("type"))
        assertFalse(json.getBoolean("installAllowed"))
        assertFalse(body.contains(phone.hostAddress!!))
        assertFalse(body.contains(peer.hostAddress!!))
        assertFalse(body.contains(cable.name))
    }

    @Test fun connectToClassicWithNoAndroidNetworkAndReviewTheResult() = screen {
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        assertEquals(1, binds)
        assertEquals(0, sends)
        authorize(false)
        assertEquals(0, sends)
        tap(R.string.find_gateway)
        authorize(true)
        await(R.string.enet_start)
        assertEquals(1, sends)
        assertEquals(0, connects)
        tap(R.string.enet_start)
        await(R.string.report_classic)
        assertEquals(1, connects)
        assertEquals(11, sent.size())
        tap(R.string.review_profile)
        await(R.string.identify_offline)
        assertNotNull(find(R.string.report_classic))
    }

    @Test fun confirmEvoReadAndRequireBothFields() = screen {
        model = "HU_NBT2"
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        authorize(true)
        await(R.string.enet_start)
        tap(R.string.enet_start)
        await(R.string.review_profile)
        assertEquals(22, sent.size())
        tap(R.string.review_profile)
        await(R.string.report_evo)
    }

    @Test fun declineReplacementBeforeDiscovery() = screen {
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        current = cable.copy(index = 10)
        authorize(true)
        await(R.string.cable_changed)
        assertEquals(0, sends)
        assertEquals(0, connects)
        assertNull(find(R.string.enet_start))
    }

    @Test fun declineDisconnectBetweenDiscoveryAndRead() = screen {
        tap(R.string.connect_cable)
        await(R.string.cable_ready)
        authorize(true)
        await(R.string.enet_start)
        current = null
        tap(R.string.enet_start)
        await(R.string.cable_changed)
        assertEquals(1, sends)
        assertEquals(0, connects)
        assertNull(find(R.string.report))
    }

    @Test fun aPrivateAddressAloneCannotStartTraffic() = screen {
        current = null
        tap(R.string.connect_cable)
        await(R.string.cable_isolate)
        assertEquals(0, binds + sends + connects)
        assertNull(find(R.string.find_gateway))
        assertNull(find(R.string.enet_start))
    }

    private fun screen(test: Screen.() -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val activity = controller.get()
            val port = CableSession(activity.getSystemService(ConnectivityManager::class.java),
                { current }, { Datagram() }, { Stream() }, ::pin)
            activity.cablePort = object : CablePort by port {
                override fun privateCablePresent() = true
            }
            Screen(activity).test()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun pin(cable: CableInterface, socket: Any) {
        assertEquals(current, cable)
        assertTrue(cable.pinRequired)
        transport += when (socket) {
            is Datagram -> "udp pin"
            is Stream -> "tcp pin"
            else -> error("Unexpected socket")
        }
        if (++pins == failPinAt) throw SocketException("Synthetic SO_BINDTOIFINDEX failure")
        pinError()?.let { throw ErrnoException("setsockopt", it) }
    }

    private inner class Datagram : DatagramSocket(null as SocketAddress?) {
        private var replied = false
        private var connectedTo: InetAddress? = null
        override fun isConnected() = connectedTo != null
        override fun getInetAddress() = connectedTo
        override fun connect(remote: SocketAddress?) {
            assertEquals(InetSocketAddress(cable.broadcast, 6811), remote)
            assertEquals("udp pin", transport.last())
            routeLookups++
            if (noRoute) throw NoRouteToHostException()
            connectedTo = cable.broadcast
        }
        override fun bind(local: SocketAddress?) {
            assertEquals(InetSocketAddress(phone, 0), local)
            transport += "udp bind"
            binds++
        }
        override fun getLocalAddress() = phone
        override fun send(packet: DatagramPacket) {
            assertEquals(cable.broadcast, packet.address)
            assertEquals(6811, packet.port)
            transport += "udp send"
            sends++
        }
        override fun receive(packet: DatagramPacket) {
            if (replied) throw SocketTimeoutException()
            replied = true
            packet.address = peer
            packet.port = 6811
            packet.length = 56
            packet.data[3] = 50
            packet.data[5] = 17
            "DIAGADR10BMWMAC".toByteArray().copyInto(packet.data, 6)
            "BMWVIN".toByteArray().copyInto(packet.data, 33)
        }
    }

    private inner class Stream : Socket() {
        private var connectedTo: InetAddress? = null
        override fun bind(local: SocketAddress?) {
            assertEquals(InetSocketAddress(phone, 0), local)
            transport += "tcp bind"
            binds++
        }
        override fun getLocalAddress() = phone
        override fun isConnected() = connectedTo != null
        override fun getInetAddress() = connectedTo
        override fun connect(target: SocketAddress?, timeout: Int) {
            assertEquals(InetSocketAddress(peer, 6801), target)
            transport += "tcp connect"
            connectedTo = peer
            connects++
            if (noIdentity) throw SocketTimeoutException()
        }
        override fun getOutputStream() = sent
        override fun getInputStream() = ByteArrayOutputStream().apply {
            DataOutputStream(this).use { frames ->
                fun field(id: Int, text: String) {
                    frames.writeInt(5 + text.length)
                    frames.writeShort(1)
                    frames.write(byteArrayOf(0x63, 0xf4.toByte(), 0x62, 0xf1.toByte(), id.toByte()))
                    frames.writeBytes(text)
                }
                field(0x97, model)
                if (model == "HU_NBT2") field(0x89, "NBTevo_Z67890A")
            }
        }.toByteArray().inputStream()
    }

    private class Screen(val activity: ProfileActivity) {
        private fun texts(view: View = activity.window.decorView): Sequence<TextView> = when {
            view.visibility != View.VISIBLE -> emptySequence()
            view is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
            view is TextView -> sequenceOf(view)
            else -> emptySequence()
        }
        fun find(id: Int) = texts().firstOrNull { it.text.toString() == activity.getString(id) }
        fun tap(id: Int) = texts().first { it.isClickable && it.text.toString() == activity.getString(id) }.performClick()
        fun authorize(accept: Boolean) {
            (ShadowDialog.getLatestDialog() as AlertDialog)
                .getButton(if (accept) DialogInterface.BUTTON_POSITIVE else DialogInterface.BUTTON_NEGATIVE)
                .performClick()
            shadowOf(Looper.getMainLooper()).idle()
        }
        fun await(id: Int) {
            repeat(400) {
                shadowOf(Looper.getMainLooper()).idle()
                if (find(id) != null) return
                Thread.sleep(10)
            }
            fail("Missing " + activity.getString(id) + " on " + texts().map { it.text }.toList())
        }
    }
    private fun ipv4(last: Int) = InetAddress.getByAddress(subnet + last.toByte()) as Inet4Address
}
