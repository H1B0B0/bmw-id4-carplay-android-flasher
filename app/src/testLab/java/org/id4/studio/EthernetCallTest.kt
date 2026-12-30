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
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.SocketFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [EthernetCallTestNetwork::class])
class EthernetCallTest {
    @Test fun manualReaderUsesTheBoundSocketOnlyForTheApprovedIdentity() {
        identify(staticLink = true) { reader, socket ->
            assertThrows(LinkIssue::class.java) { reader.discover() }
            assertThrows(LinkIssue::class.java) { reader.checkLocalLink() }
            assertThrows(LinkIssue::class.java) { reader.identify("169.254.2.9") }
            assertEquals(0, socket.writes)
            assertEquals(EnetIdentity.Family.EVO, reader.identify("169.254.2.7").family)
            assertEquals(2, socket.writes)
            assertTrue(socket.closed)
        }
    }

    @Test fun manualReaderStopsBeforeVersionIfLinkChangesAfterTheFirstField() {
        var matches = true
        identify(accepts = { matches }, staticLink = true) { reader, socket ->
            socket.afterWrite = { matches = false }
            assertThrows(LinkIssue::class.java) { reader.identify("169.254.2.7") }
            assertEquals(1, socket.writes)
            assertTrue(socket.closed)
        }
    }

    @Test fun cancelClosesTheActiveOperationAndRefusesItsResult() {
        val call = EthernetCall()
        val reading = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val closeCount = AtomicInteger()
        val socket = Closeable {
            closeCount.incrementAndGet()
            closed.countDown()
        }
        val task = FutureTask {
            assertThrows(LinkIssue::class.java) {
                call.withSocket(socket) {
                    reading.countDown()
                    assertTrue(closed.await(5, TimeUnit.SECONDS))
                    "stale result"
                }
            }
        }
        val worker = Thread(task).apply { isDaemon = true }
        worker.start()
        try {
            assertTrue(reading.await(5, TimeUnit.SECONDS))
            call.close()
            assertEquals(R.string.bad_link, task.get(5, TimeUnit.SECONDS).reason)
        } finally {
            call.close()
        }
        assertEquals(1, closeCount.get())
    }

    @Test fun cancellationClosesALateSocketWithoutStartingTheOperation() {
        val call = EthernetCall()
        var closed = 0
        call.close()
        assertThrows(LinkIssue::class.java) {
            call.withSocket(Closeable { closed++ }) { fail("Unexpected late socket operation") }
        }
        assertEquals(1, closed)
    }

    @Test fun optionalVersionCanBeAbsentWhileTheLinkRemainsValid() {
        identify { reader, socket ->
            val identity = reader.identify("169.254.2.7")
            assertEquals(EnetIdentity.Family.EVO, identity.family)
            assertNull(identity.firmware)
            assertEquals(2, socket.writes)
            assertTrue(socket.closed)
        }
    }

    @Test fun cancellationDuringOptionalVersionCannotReturnAnEvoIdentity() {
        val call = EthernetCall()
        identify(call) { reader, socket ->
            socket.afterWrite = { if (socket.writes == 2) call.close() }
            assertEquals(R.string.bad_link, assertThrows(LinkIssue::class.java) {
                reader.identify("169.254.2.7")
            }.reason)
            assertEquals(2, socket.writes)
            assertTrue(socket.closed)
        }
    }

    @Test fun networkInvalidationDuringOptionalVersionCannotReturnAnEvoIdentity() {
        var current = true
        identify(accepts = { current }) { reader, socket ->
            socket.afterWrite = { if (socket.writes == 2) current = false }
            assertEquals(R.string.bad_link, assertThrows(LinkIssue::class.java) {
                reader.identify("169.254.2.7")
            }.reason)
            assertEquals(2, socket.writes)
            assertTrue(socket.closed)
        }
    }

    @Suppress("DEPRECATION")
    private fun identify(
        call: EthernetCall = EthernetCall(),
        accepts: () -> Boolean = { true },
        staticLink: Boolean = false,
        test: (EthernetReader, EthernetIdentitySocket) -> Unit,
    ) {
        val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        val connectivity = shadowOf(manager)
        val network = ShadowNetwork.newInstance(41)
        connectivity.clearAllNetworks()
        connectivity.addNetwork(network, ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_ETHERNET, 0, true, true))
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        connectivity.setNetworkCapabilities(network, caps)
        val link = LinkProperties()
        link.interfaceName = "fixture"
        val local = InetAddress.getByName(if (staticLink) "169.254.250.250" else "169.254.5.8")
        val prefix = InetAddress.getByAddress(byteArrayOf(169.toByte(), 254.toByte(), 0, 0))
        link.setLinkAddresses(listOf(LinkAddress::class.java
            .getConstructor(InetAddress::class.java, Integer.TYPE).newInstance(local, 16)))
        link.addRoute(RouteInfo::class.java
            .getConstructor(IpPrefix::class.java, InetAddress::class.java, String::class.java)
            .newInstance(IpPrefix(prefix, 16), null, "fixture"))
        if (staticLink) link.addRoute(RouteInfo::class.java
            .getConstructor(IpPrefix::class.java, InetAddress::class.java, String::class.java)
            .newInstance(IpPrefix(InetAddress.getByName("0.0.0.0"), 0), InetAddress.getByName(Probe.HOST), "fixture"))
        connectivity.setLinkProperties(network, link)
        val socket = EthernetIdentitySocket()
        EthernetCallTestNetwork.testSocket = socket
        try {
            val manual = if (staticLink) {
                val bound = requireNotNull(EthernetSetup.inspectSelected(manager, network) { _, _ -> }.verified)
                val resolve: (java.net.Inet4Address) -> Network? = { target ->
                    network.takeIf { target.hostAddress == "169.254.2.7" &&
                        ManualEnetRoute.verify(manager, it, target, bound) }
                }
                resolve
            } else null
            test(EthernetReader(manager, Evidence(), call, manual) { it == network && accepts() }, socket)
        } finally {
            call.close()
            EthernetCallTestNetwork.testSocket = null
        }
    }
}

@Implements(Network::class)
class EthernetCallTestNetwork : ShadowNetwork() {
    companion object {
        internal var testSocket: EthernetIdentitySocket? = null
    }

    @Implementation
    fun getSocketFactory(): SocketFactory = object : SocketFactory() {
        override fun createSocket(): Socket = checkNotNull(testSocket)
        override fun createSocket(host: String, port: Int): Socket = error("Unexpected socket setup")
        override fun createSocket(host: InetAddress, port: Int): Socket = error("Unexpected socket setup")
        override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int): Socket =
            error("Unexpected socket setup")
        override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int): Socket =
            error("Unexpected socket setup")
    }
}

internal class EthernetIdentitySocket : Socket() {
    var closed = false
        private set
    var writes = 0
        private set
    var afterWrite: () -> Unit = {}

    private val response = ByteArrayInputStream(
        byteArrayOf(0, 0, 0, 12, 0, 1, 0x63, 0xf4.toByte(), 0x62, 0xf1.toByte(), 0x97.toByte()) +
            "HU_NBT2".toByteArray(Charsets.US_ASCII))

    override fun connect(endpoint: SocketAddress, timeout: Int) {
        val expected = InetSocketAddress(InetAddress.getByAddress(byteArrayOf(169.toByte(), 254.toByte(), 2, 7)), 6801)
        assertEquals(expected, endpoint)
    }

    override fun setSoTimeout(timeout: Int) = Unit
    override fun getInputStream() = response
    override fun getOutputStream(): OutputStream = object : OutputStream() {
        override fun write(value: Int) = error("Expected a complete request")
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            assertEquals(11, length)
            writes++
            afterWrite()
            if (closed) throw IOException("Socket closed")
        }
    }

    override fun close() {
        closed = true
    }
}
