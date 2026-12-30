// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager.NetworkCallback
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import org.id4.studio.EthernetLease.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EthernetLeaseTest {
    @Test
    fun requestsOnlyTheConstrainedEthernetNetworkOnce() {
        val service = FakeConnectivity()
        val states = mutableListOf<State>()
        val lease = service.lease { states.add(it) }
        assertFalse(lease.active)
        assertNull(lease.network)
        assertEquals(0, service.requests)

        lease.start()
        lease.start()

        assertEquals(1, service.requests)
        assertEquals(25_000, service.timeout)
        assertSame(Looper.getMainLooper(), service.handler.looper)
        assertEquals(setOf(NetworkCapabilities.TRANSPORT_ETHERNET), service.request.transportTypes.toSet())
        assertEquals(
            setOf(
                NetworkCapabilities.NET_CAPABILITY_NOT_VPN,
                NetworkCapabilities.NET_CAPABILITY_TRUSTED,
                NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED,
            ),
            service.request.capabilities.toSet(),
        )
        assertNull(service.request.networkSpecifier)
        assertTrue(lease.active)
        assertNull(lease.network)
        assertEquals(listOf(State.REQUESTING), states)
    }

    @Test
    fun retainsOneNetworkAndReleasesItOnLoss() {
        val service = FakeConnectivity()
        val states = mutableListOf<State>()
        val lease = service.lease { states.add(it) }
        val network = ShadowNetwork.newInstance(41)
        lease.start()

        service.callback.onAvailable(network)
        service.callback.onAvailable(ShadowNetwork.newInstance(41))
        service.callback.onLost(ShadowNetwork.newInstance(42))
        assertSame(network, lease.network)
        assertTrue(lease.active)
        assertEquals(listOf(State.REQUESTING, State.AVAILABLE), states)

        service.callback.onLost(ShadowNetwork.newInstance(41))
        service.callback.onAvailable(ShadowNetwork.newInstance(42))
        lease.close()
        assertNull(lease.network)
        assertFalse(lease.active)
        assertEquals(listOf(service.callback), service.released)
        assertEquals(listOf(State.REQUESTING, State.AVAILABLE, State.LOST), states)
    }

    @Test
    fun stopsOnReplacementWithoutExposingTheOtherNetwork() {
        val service = FakeConnectivity()
        val observed = mutableListOf<Pair<State, Int?>>()
        lateinit var lease: EthernetLease
        val first = ShadowNetwork.newInstance(41)
        val second = ShadowNetwork.newInstance(42)
        lease = service.lease { state ->
            observed.add(state to lease.network?.let { if (it === first) 41 else 42 })
        }
        lease.start()
        service.callback.onAvailable(first)
        service.callback.onAvailable(second)
        service.callback.onLost(first)
        assertFalse(lease.active)
        assertNull(lease.network)
        assertEquals(listOf(service.callback), service.released)
        assertEquals(listOf(State.REQUESTING to null, State.AVAILABLE to 41, State.LOST to null), observed)
    }

    @Test
    fun handlesTimeoutAndAnAlreadyUnregisteredCallback() {
        val service = FakeConnectivity(releaseFailure = IllegalArgumentException())
        val states = mutableListOf<State>()
        val lease = service.lease { states.add(it) }
        lease.start()
        service.callback.onUnavailable()
        service.callback.onAvailable(ShadowNetwork.newInstance(41))
        service.callback.onUnavailable()
        lease.close()
        assertFalse(lease.active)
        assertNull(lease.network)
        assertEquals(listOf(service.callback), service.released)
        assertEquals(listOf(State.REQUESTING, State.TIMEOUT), states)
    }

    @Test
    fun reportsRequestRefusalAndDoesNotRetry() {
        val service = FakeConnectivity(requestFailure = SecurityException())
        val states = mutableListOf<State>()
        val lease = service.lease { states.add(it) }
        lease.start()
        service.callback.onAvailable(ShadowNetwork.newInstance(41))
        lease.start()
        lease.close()
        assertFalse(lease.active)
        assertNull(lease.network)
        assertEquals(1, service.requests)
        assertEquals(listOf(service.callback), service.released)
        assertEquals(listOf(State.REFUSED), states)
    }

    @Test
    fun releasesExactlyOnceWhenTheScreenClosesWhileRequesting() {
        val service = FakeConnectivity()
        val states = mutableListOf<State>()
        val lease = service.lease { states.add(it) }
        lease.start()
        lease.close()
        lease.close()
        service.callback.onAvailable(ShadowNetwork.newInstance(41))
        service.callback.onUnavailable()
        assertFalse(lease.active)
        assertNull(lease.network)
        assertEquals(listOf(service.callback), service.released)
        assertEquals(listOf(State.REQUESTING, State.RELEASED), states)
    }

    @Test
    fun closesFromAnAvailabilityListenerAndIgnoresLaterCallbacks() {
        val service = FakeConnectivity()
        val states = mutableListOf<State>()
        lateinit var lease: EthernetLease
        lease = service.lease { state ->
            states.add(state)
            if (state == State.AVAILABLE) lease.close()
        }
        val network = ShadowNetwork.newInstance(41)
        lease.start()
        service.callback.onAvailable(network)
        service.callback.onLost(network)
        assertFalse(lease.active)
        assertNull(lease.network)
        assertEquals(listOf(service.callback), service.released)
        assertEquals(listOf(State.REQUESTING, State.AVAILABLE, State.RELEASED), states)
    }

    private class FakeConnectivity(
        private val requestFailure: RuntimeException? = null,
        private val releaseFailure: RuntimeException? = null,
    ) {
        var requests = 0
        var timeout = 0
        lateinit var request: NetworkRequest
        lateinit var callback: NetworkCallback
        lateinit var handler: Handler
        val released = mutableListOf<NetworkCallback>()

        fun lease(changed: (State) -> Unit): EthernetLease = EthernetLease(
            requestNetwork = { request, callback, handler, timeout ->
                this.requests++
                this.request = request
                this.callback = callback
                this.handler = handler
                this.timeout = timeout
                requestFailure?.let { throw it }
            },
            releaseNetwork = { callback ->
                released.add(callback)
                releaseFailure?.let { throw it }
            },
            changed = changed,
        )
    }
}
