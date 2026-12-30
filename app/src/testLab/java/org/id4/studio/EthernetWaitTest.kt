// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.LinkAddress
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EthernetWaitTest {
    @Test
    fun returnsImmediatelyWhenAnAdapterIsNotRequiredAndNoneIsPresent() {
        val observer = FakeObserver(networks = { emptyList() })

        assertNull(observer.settle(waitForAdapter = false))
        assertTrue(observer.waits.isEmpty())
        assertEquals(1, observer.unregisterCount)
    }

    @Test
    fun observesAnAdapterThenWaitsForItsAddressesAndDirectRoute() {
        val observer = FakeObserver(
            networks = { now -> if (now < 250L) emptyList() else listOf("eth0") },
            waiting = { _, now ->
                now < 500L || EthernetWait.waitingForIpv4(
                    if (now < 750L) emptyList() else listOf(linkAddress("169.254.2.3", 16)),
                ) { now >= 1000L }
            },
        )

        assertEquals("eth0", observer.settle())
        assertEquals(listOf(250L, 250L, 250L, 250L), observer.waits)
        assertEquals(1, observer.unregisterCount)
    }

    @Test
    fun usesOneTimeoutAcrossAdapterDiscoveryAndLinkConfiguration() {
        val observer = FakeObserver(networks = { now -> if (now < 500L) emptyList() else listOf("eth0") })

        assertEquals("eth0", observer.settle(timeoutMs = 610L))
        assertEquals(listOf(250L, 250L, 110L), observer.waits)
        assertEquals(610L, observer.now)
        assertEquals(1, observer.unregisterCount)
    }

    @Test
    fun waitsForTheSelectedNetworkToAppearAndAcquireItsAddressWithinOneTimeout() {
        val observer = FakeObserver(
            networks = { now -> if (now < 250L) emptyList() else listOf("eth0") },
            waiting = { _, now -> now < 500L },
        )

        assertEquals("eth0", observer.settle(timeoutMs = 500L, expected = "eth0"))
        assertEquals(listOf(250L, 250L), observer.waits)
        assertEquals(1, observer.unregisterCount)
    }

    @Test
    fun stopsAsSoonAsADifferentNetworkAppearsDuringTheSelectedWait() {
        val observer = FakeObserver(
            networks = { now -> if (now < 250L) emptyList() else listOf("eth1") },
            waiting = { _, _ -> error("Must not inspect IPv4 on the wrong network") },
        )

        assertThrows(LinkIssue::class.java) { observer.settle(expected = "eth0") }
        assertEquals(listOf(250L), observer.waits)
        assertEquals(1, observer.unregisterCount)
    }

    @Test
    fun expiresWhenTheSelectedNetworkNeverAppears() {
        val observer = FakeObserver(networks = { emptyList() })

        assertNull(observer.settle(timeoutMs = 320L, expected = "eth0"))
        assertEquals(listOf(250L, 70L), observer.waits)
        assertEquals(1, observer.unregisterCount)
    }

    @Test
    fun pollsUntilTheDeadlineWhenCallbackRegistrationIsUnavailable() {
        val observer = FakeObserver(networks = { emptyList() }, registers = false)

        assertNull(observer.settle(timeoutMs = 501L))
        assertEquals(listOf(250L, 250L, 1L), observer.waits)
        assertEquals(1, observer.registerCount)
        assertEquals(0, observer.unregisterCount)
    }

    @Test
    fun rejectsRemovalOfTheObservedAdapter() {
        val observer = FakeObserver(networks = { now -> if (now == 0L) listOf("eth0") else emptyList() })

        assertThrows(LinkIssue::class.java) { observer.settle() }
        assertEquals(listOf(250L), observer.waits)
        assertEquals(1, observer.unregisterCount)
    }

    @Test
    fun rejectsReplacementOfTheObservedAdapter() {
        val observer = FakeObserver(networks = { now -> if (now == 0L) listOf("eth0") else listOf("eth1") })

        assertThrows(LinkIssue::class.java) { observer.settle() }
        assertEquals(listOf(250L), observer.waits)
        assertEquals(1, observer.unregisterCount)
    }

    @Test
    fun rejectsTwoAdaptersEvenWhenOneWasPreviouslyObserved() {
        val observer = FakeObserver(
            networks = { now -> if (now == 0L) listOf("eth0") else listOf("eth0", "eth1") },
        )

        assertThrows(LinkIssue::class.java) { observer.settle() }
        assertEquals(listOf(250L), observer.waits)
        assertEquals(1, observer.unregisterCount)
    }

    @Test
    fun returnsImmediatelyForAnInvalidIpv4Configuration() {
        val invalidConfigurations = listOf(
            listOf(linkAddress("192.168.10.2", 24)),
            listOf(linkAddress("169.254.0.2", 16)),
            listOf(linkAddress("169.254.255.2", 16)),
            listOf(linkAddress("169.254.2.3", 24)),
            listOf(linkAddress("169.254.2.3", 16), linkAddress("169.254.2.4", 16)),
        )

        for (addresses in invalidConfigurations) {
            val observer = FakeObserver(waiting = { _, _ -> EthernetWait.waitingForIpv4(addresses) { false } })
            assertEquals("eth0", observer.settle())
            assertTrue(observer.waits.isEmpty())
            assertEquals(1, observer.unregisterCount)
        }
    }

    @Test
    fun ignoresIpv6WhenCheckingForExactlyOneLinkLocalIpv4Address() {
        val ipv6 = linkAddress("fe80::2", 64)
        val ipv4 = linkAddress("169.254.2.3", 16)

        assertTrue(EthernetWait.waitingForIpv4(listOf(ipv6)) { false })
        assertTrue(EthernetWait.waitingForIpv4(listOf(ipv6, ipv4)) { false })
        assertFalse(EthernetWait.waitingForIpv4(listOf(ipv6, ipv4)) { true })
    }

    @Test
    fun unregistersAndPropagatesInterruption() {
        val interrupted = InterruptedException("test interruption")
        val observer = FakeObserver(onWait = { throw interrupted })

        assertEquals(interrupted, assertThrows(InterruptedException::class.java) { observer.settle() })
        assertEquals(1, observer.unregisterCount)
    }

    private fun linkAddress(address: String, prefixLength: Int) =
        LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
            .newInstance(InetAddress.getByName(address), prefixLength)

    private class FakeObserver(
        private val networks: (Long) -> List<String> = { listOf("eth0") },
        private val waiting: (String, Long) -> Boolean = { _, _ -> true },
        private val registers: Boolean = true,
        private val onWait: (Long) -> Unit = {},
    ) : EthernetWait.Observer<String> {
        var now = 0L
            private set
        var registerCount = 0
            private set
        var unregisterCount = 0
            private set
        val waits = mutableListOf<Long>()

        fun settle(waitForAdapter: Boolean = true, timeoutMs: Long = 4000L, expected: String? = null): String? =
            EthernetWait.settle(this, waitForAdapter, timeoutMs, expected) { now }

        override fun register(): Boolean {
            registerCount++
            return registers
        }

        override fun unregister() {
            unregisterCount++
        }

        override fun ethernetNetworks(): List<String> = networks(now)

        override fun waitingForLink(network: String): Boolean = waiting(network, now)

        override fun awaitChange(timeoutMs: Long) {
            waits.add(timeoutMs)
            onWait(timeoutMs)
            now += timeoutMs
        }
    }
}
