// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.DialogInterface
import android.net.ConnectivityManager
import android.os.Looper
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
    private val sent = ByteArrayOutputStream()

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
                { current }, { Datagram() }, { Stream() })
            activity.cablePort = object : CablePort by port {
                override fun privateCablePresent() = true
            }
            Screen(activity).test()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private inner class Datagram : DatagramSocket(null as SocketAddress?) {
        private var replied = false
        override fun bind(local: SocketAddress?) {
            assertEquals(InetSocketAddress(phone, 0), local)
            binds++
        }
        override fun getLocalAddress() = phone
        override fun send(packet: DatagramPacket) {
            assertEquals(cable.broadcast, packet.address)
            assertEquals(6811, packet.port)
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
            binds++
        }
        override fun getLocalAddress() = phone
        override fun isConnected() = connectedTo != null
        override fun getInetAddress() = connectedTo
        override fun connect(target: SocketAddress?, timeout: Int) {
            assertEquals(InetSocketAddress(peer, 6801), target)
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

    private class Screen(private val activity: ProfileActivity) {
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
