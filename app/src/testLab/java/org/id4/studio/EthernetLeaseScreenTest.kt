// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.app.Activity
import android.content.Intent

import android.net.ConnectivityManager
import android.net.ConnectivityManager.NetworkCallback
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowConnectivityManager
import org.robolectric.shadows.ShadowNetwork
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [EthernetLeaseConnectivity::class])
class EthernetLeaseScreenTest {
    @Test fun failedIpv4ReportLeadsToPassiveCheckBeforeAnExplicitRequest() {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val activity = controller.get()
            val screen = Screen(activity)
            activity.diagnostics = screen.diagnostics
            screen.connectivity.clearAllNetworks()
            val data = Evidence().apply {
                ethernet = true
                route = false
                reason = Evidence.Reason.NO_IPV4
            }.json("0.1.0-beta.4-lab", 34, true)
            val uri = pickerFixture(activity, "failed-link.json", data.byteInputStream())
            screen.tap(R.string.import_report)
            val picker = shadowOf(activity).nextStartedActivityForResult.intent
            shadowOf(activity).receiveResult(picker, Activity.RESULT_OK, Intent().setData(uri))
            screen.await(R.string.report_no_ip)
            assertTrue(screen.connectivity.requests.isEmpty())
            screen.tap(R.string.quick_link)
            screen.await(R.string.lease_start)
            assertTrue(screen.connectivity.requests.isEmpty())
            assertNotNull(screen.find(R.string.no_adapter))
            screen.tap(R.string.lease_start)
            assertNotNull(screen.find(R.string.lease_wait))
            val request = screen.connectivity.requests.single()
            request.deliverTimeout()
            assertNotNull(screen.find(R.string.lease_timeout))
            assertNotNull(screen.find(R.string.usb_hint_none))
            assertFalse(requireNotNull(screen.find(R.string.find_gateway)).isEnabled)
            assertFalse(requireNotNull(screen.find(R.string.enet_start)).isEnabled)
            assertNull(screen.find(R.string.review_profile))
            assertNull(screen.connectivity.activeRequest)
            assertEquals(0, screen.diagnostics.calls.get())
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun lossBeforeTheLocalCheckCompletesInvalidatesThePendingResult() = withScreen { screen, _ ->
        screen.connectivity.clearAllNetworks()
        screen.tap(R.string.lease_start)
        val request = screen.connectivity.requests.single()
        val network = ShadowNetwork.newInstance(41)
        request.deliverAvailable(network)
        request.callback.onLost(network)
        assertNull(screen.connectivity.activeRequest)
        assertNotNull(screen.find(R.string.lease_lost))
        screen.awaitIdle()
        assertNotNull(screen.find(R.string.lease_lost))
        assertNull(screen.find(R.string.report))
        assertFalse(requireNotNull(screen.find(R.string.find_gateway)).isEnabled)
        assertFalse(requireNotNull(screen.find(R.string.enet_start)).isEnabled)
    }

    @Test fun activeRequestStartsOnlyOnTapAndCanBeStopped() = withScreen { screen, _ ->
        val cm = screen.connectivity
        assertTrue(cm.requests.isEmpty())
        assertNull(cm.activeRequest)
        screen.tap(R.string.lease_start)

        val request = cm.requests.single()
        assertTrue(request.specification.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        assertFalse(request.specification.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
        assertFalse(request.specification.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
        assertTrue(request.specification.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
        assertTrue(request.specification.hasCapability(NetworkCapabilities.NET_CAPABILITY_TRUSTED))
        assertTrue(request.specification.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED))
        assertFalse(request.specification.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        assertEquals(25_000, request.timeout)
        assertSame(Looper.getMainLooper(), request.handler.looper)
        assertNull(screen.manager.boundNetworkForProcess)
        assertNotNull(screen.find(R.string.lease_wait))

        screen.tap(R.string.lease_stop)
        assertNull(cm.activeRequest)
        assertEquals(listOf(request.callback), cm.releases)
        request.deliverTimeout()
        assertNull(screen.find(R.string.lease_timeout))
        assertEquals(1, cm.requests.size)
        assertEquals(1, cm.releases.size)
    }

    @Test fun timeoutEndsTheRequestAndLeavesAnExplicitRetry() = withScreen { screen, _ ->
        screen.tap(R.string.lease_start)
        val cm = screen.connectivity
        val first = cm.requests.single()

        first.deliverTimeout()
        assertNotNull(screen.find(R.string.lease_timeout))
        assertNull(cm.activeRequest)
        assertEquals(listOf(first.callback), cm.releases)
        screen.tap(R.string.lease_start)
        val retry = cm.requests.last()
        assertEquals(2, cm.requests.size)
        assertNotSame(first.callback, retry.callback)
        assertSame(retry, cm.activeRequest)
        first.deliverTimeout()
        assertSame(retry, cm.activeRequest)
        assertNotNull(screen.find(R.string.lease_wait))
    }

    @Test fun returningHomeReleasesTheRequest() = withScreen { screen, _ ->
        screen.tap(R.string.lease_start)
        val cm = screen.connectivity
        val request = cm.requests.single()
        screen.tap(R.string.home)

        assertNull(cm.activeRequest)
        assertEquals(listOf(request.callback), cm.releases)
        request.deliverTimeout()
        assertNull(screen.find(R.string.lease_timeout))
        assertNotNull(screen.find(R.string.enet))
        assertEquals(1, cm.requests.size)
    }

    @Test fun stoppingTheActivityReleasesTheRequest() = withScreen { screen, controller ->
        screen.tap(R.string.lease_start)
        val cm = screen.connectivity
        val request = cm.requests.single()

        controller.pause().stop()
        assertNull(cm.activeRequest)
        assertEquals(listOf(request.callback), cm.releases)
        controller.restart().resume().visible()
        assertEquals(1, cm.requests.size)
        request.deliverTimeout()
        assertNull(screen.find(R.string.lease_timeout))
    }

    @Test fun availableCallbackDoesNotTriggerDiscoveryOrOfferAnUnverifiedProfile() = withScreen { screen, _ ->
        screen.tap(R.string.lease_start)
        val request = screen.connectivity.requests.single()
        request.deliverAvailable(ShadowNetwork.newInstance(41))

        assertNotNull(screen.find(R.string.lease_held))
        screen.await(R.string.bad_link)
        assertNull(screen.find(R.string.route))
        assertNull(screen.find(R.string.suggested))
        assertFalse(requireNotNull(screen.find(R.string.find_gateway)).isEnabled)
        assertFalse(requireNotNull(screen.find(R.string.enet_start)).isEnabled)
        assertNull(screen.manager.boundNetworkForProcess)
    }

    private fun withScreen(test: (Screen, ActivityController<ProfileActivity>) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val screen = Screen(controller.get())
            screen.activity.diagnostics = screen.diagnostics
            screen.tap(R.string.enet)
            assertNotNull(screen.find(R.string.lease_start))
            test(screen, controller)
            assertEquals(0, screen.diagnostics.calls.get())
            assertNull(screen.find(R.string.review_profile))
            assertNull(shadowOf(screen.activity).nextStartedActivity)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Screen(val activity: ProfileActivity) {
        val diagnostics = NoRemoteDiagnostics()
        val manager: ConnectivityManager = activity.getSystemService(ConnectivityManager::class.java)
        val connectivity: EthernetLeaseConnectivity = Shadow.extract(manager)

        fun find(id: Int) = texts(activity.window.decorView)
            .firstOrNull { it.text.toString() == activity.getString(id) }

        fun tap(id: Int) {
            val view = texts(activity.window.decorView).firstOrNull {
                it.isClickable && it.isEnabled && it.text.toString() == activity.getString(id)
            }
            assertTrue(requireNotNull(view) { activity.getString(id) }.performClick())
        }

        fun awaitIdle() {
            repeat(700) {
                shadowOf(Looper.getMainLooper()).idle()
                if (!activity.isChecking()) return
                Thread.sleep(10)
            }
            fail("Local Ethernet check did not stop")
        }

        private fun ProfileActivity.isChecking(): Boolean =
            StudioDiagnostics::class.java.getDeclaredField("running").apply { isAccessible = true }
                .getBoolean(this)

        fun await(id: Int) {
            repeat(700) {
                shadowOf(Looper.getMainLooper()).idle()
                if (find(id) != null) return
                Thread.sleep(10)
            }
            fail("Missing ${activity.getString(id)}")
        }

        private fun texts(view: View): Sequence<TextView> = when {
            view.visibility != View.VISIBLE -> emptySequence()
            view is ViewGroup -> (0 until view.childCount).asSequence()
                .flatMap { texts(view.getChildAt(it)) }
            view is TextView -> sequenceOf(view)
            else -> emptySequence()
        }
    }

    private class NoRemoteDiagnostics : Diagnostics {
        val calls = AtomicInteger()

        private fun unexpected(): Nothing {
            calls.incrementAndGet()
            error("An Ethernet availability request must not invoke diagnostic transport")
        }
        override fun discover(): String = unexpected()
        override fun identify(gateway: String): EnetIdentity = unexpected()
        override fun checkLocalLink() = unexpected()
        override fun available() = unexpected()
        override fun inspect(pin: String, password: ByteArray) = unexpected()
    }
}

@Implements(ConnectivityManager::class)
class EthernetLeaseConnectivity : ShadowConnectivityManager() {
    data class Request(
        val specification: NetworkRequest,
        val callback: NetworkCallback,
        val handler: Handler,
        val timeout: Int,
    ) {
        fun deliverTimeout() {
            handler.post { callback.onUnavailable() }
            shadowOf(handler.looper).idle()
        }

        fun deliverAvailable(network: Network) {
            handler.post { callback.onAvailable(network) }
            shadowOf(handler.looper).idle()
        }
    }

    val requests = mutableListOf<Request>()
    val releases = mutableListOf<NetworkCallback>()
    var activeRequest: Request? = null
        private set

    @Implementation
    protected override fun requestNetwork(
        request: NetworkRequest,
        callback: NetworkCallback,
        handler: Handler,
        timeoutMs: Int,
    ) {
        check(activeRequest == null) { "A second request was registered before the first was released" }
        val call = Request(request, callback, handler, timeoutMs)
        requests.add(call)
        activeRequest = call
    }

    @Implementation
    protected override fun unregisterNetworkCallback(callback: NetworkCallback) {
        if (requests.none { it.callback === callback }) {
            super.unregisterNetworkCallback(callback)
            return
        }
        check(activeRequest?.callback === callback) { "Ethernet request was released more than once" }
        activeRequest = null
        releases.add(callback)
    }
}
