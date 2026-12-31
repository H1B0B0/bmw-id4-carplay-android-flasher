// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.system.ErrnoException
import android.system.OsConstants
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketAddress
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CablePinTimingTest {
    @Test fun cancellationDuringPauseLeavesTheFirstSocketClosed() {
        Fixture().use { fixture ->
            val port = fixture.session(onPause = { fixture.call.close() })

            assertThrows(LinkIssue::class.java) { port.check(fixture.call) }

            fixture.assertOneClosedAttempt()
            assertEquals(1, fixture.pauses)
        }
    }

    @Test fun cableIndexOrAddressChangeDuringPausePreventsAnotherAttempt() {
        val changes = listOf<(CableInterface) -> CableInterface>(
            { cable -> cable.copy(index = cable.index + 1) },
            { cable -> cable.copy(local = address(18)) },
        )
        for (change in changes) {
            Fixture().use { fixture ->
                val port = fixture.session(onPause = { fixture.current = change(fixture.original) })

                val issue = assertThrows(LinkIssue::class.java) { port.check(fixture.call) }

                assertEquals(R.string.cable_changed, issue.reason)
                fixture.assertOneClosedAttempt()
                assertTrue(fixture.pauses > 0)
            }
        }
    }

    @Test fun unsupportedPinStopsWithoutPausingOrReopening() {
        Fixture().use { fixture ->
            val port = fixture.session(error = OsConstants.ENOPROTOOPT)

            val issue = assertThrows(LinkIssue::class.java) { port.check(fixture.call) }

            assertEquals(R.string.cable_pin_unsupported, issue.reason)
            fixture.assertOneClosedAttempt()
            assertEquals(0, fixture.pauses)
        }
    }

    @Test fun discoveryNeverRetriesTransientPinOrSendsAPacket() {
        Fixture().use { fixture ->
            val port = fixture.session()

            val issue = assertThrows(LinkIssue::class.java) { port.discover(fixture.call, fixture.original) }

            assertEquals(R.string.cable_pin, issue.reason)
            fixture.assertOneClosedAttempt()
            assertEquals(0, fixture.pauses)
        }
    }

    private class Fixture : AutoCloseable {
        val original = CableInterface("eth0", 8, address(17), address(255), network = null, pinRequired = true)
        var current = original
        val call = EthernetCall()
        var pauses = 0
            private set
        private var elapsed = 0L
        private var pins = 0
        private val sockets = mutableListOf<Datagram>()

        fun session(error: Int = OsConstants.EAGAIN, onPause: () -> Unit = {}) = CableSession(
            RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java),
            snapshot = { current },
            datagram = { Datagram(original.local).also { sockets += it } },
            stream = { throw AssertionError("Unexpected stream") },
            pin = { cable, socket ->
                assertEquals(original, cable)
                assertSame(sockets.last(), socket)
                assertFalse(sockets.last().isClosed)
                pins++
                throw ErrnoException("setsockopt", error)
            },
            now = { elapsed },
            pause = { delay ->
                assertTrue(delay > 0)
                assertOneClosedAttempt()
                elapsed += delay
                pauses++
                onPause()
            },
        )

        fun assertOneClosedAttempt() {
            assertEquals(1, sockets.size)
            assertEquals(1, pins)
            assertTrue(sockets.single().isClosed)
        }

        override fun close() {
            call.close()
            sockets.forEach(Datagram::close)
        }
    }

    private class Datagram(private val address: Inet4Address) : DatagramSocket(null as SocketAddress?) {
        override fun bind(local: SocketAddress?) {
            assertEquals(InetSocketAddress(address, 0), local)
        }

        override fun getLocalAddress() = address
        override fun connect(remote: SocketAddress?) {
            throw AssertionError("Unexpected route lookup")
        }

        override fun send(packet: DatagramPacket?) {
            throw AssertionError("Unexpected datagram send")
        }

        override fun receive(packet: DatagramPacket?) {
            throw AssertionError("Unexpected datagram receive")
        }
    }

    private companion object {
        fun address(last: Int) = InetAddress.getByAddress(byteArrayOf(10, 52, 97, last.toByte())) as Inet4Address
    }
}
