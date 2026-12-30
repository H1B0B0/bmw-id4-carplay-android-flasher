// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.DialogInterface
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.RouteInfo
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [EthernetLeaseConnectivity::class])
class EthernetLateScreenTest {
    @Test fun manualRouteAllowsOnlyTheExplicitGatewayFromTheSelectedEthernet() = withScreen { screen, _ ->
        screen.startStatic()
        assertFalse(screen.findGateway.isEnabled)
        assertTrue(screen.identify.isEnabled)
        assertNull(screen.find(R.string.route))
        screen.fixture.assertRemoteCalls()
        screen.gateway.setText(Probe.HOST)
        screen.tap(R.string.enet_start)
        screen.await { screen.find(R.string.link_headunit) != null }
        screen.fixture.assertRemoteCalls()
        screen.gateway.setText(GATEWAY)
        screen.tap(R.string.enet_start)
        screen.await { screen.find(R.string.review_profile) != null }
        assertFalse(screen.findGateway.isEnabled)
        screen.fixture.assertRemoteCalls(identify = 1)
    }

    @Test fun manualRouteDeclinesAChangedRouteBeforeAndroidHasDeliveredTheChange() = withScreen { screen, _ ->
        screen.startStatic()
        screen.gateway.setText(GATEWAY)
        screen.connectivity.setLinkProperties(screen.network, properties(LOCAL_IP))
        screen.tap(R.string.enet_start)
        screen.awaitIdle()
        screen.fixture.assertRemoteCalls()
        assertFalse(screen.findGateway.isEnabled)
        assertFalse(screen.identify.isEnabled)
        assertTrue(screen.gateway.text.isNullOrEmpty())
    }

    @Test fun manualRouteDoesNotSendToThisPhonesOwnAddress() = withScreen { screen, _ ->
        screen.startStatic()
        screen.gateway.setText(LOCAL_IP)
        screen.tap(R.string.enet_start)
        screen.awaitIdle()
        screen.fixture.assertRemoteCalls()
        assertNull(screen.find(R.string.review_profile))
    }

    @Test fun anOpenConsentDialogCannotApproveAnotherRevision() = withScreen { screen, _ ->
        screen.startReady()
        screen.tap(R.string.find_gateway)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        screen.changeLink(properties(SECOND_IP))
        screen.awaitReady()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        screen.awaitIdle()
        screen.fixture.assertRemoteCalls()
        assertTrue(screen.gateway.text.isNullOrEmpty())
    }

    @Test fun theReaderDetectsDriftBeforeTheAndroidCallbackArrives() = withScreen { screen, _ ->
        screen.startReady()
        screen.gateway.setText(GATEWAY)
        screen.connectivity.setLinkProperties(screen.network, properties(SECOND_IP))
        screen.tap(R.string.enet_start)
        screen.awaitIdle()
        assertNotNull(screen.find(R.string.bad_link))
        assertFalse(screen.findGateway.isEnabled)
        assertFalse(screen.identify.isEnabled)
        assertTrue(screen.gateway.text.isNullOrEmpty())
        screen.fixture.assertRemoteCalls()
        screen.changeLink(properties(SECOND_IP))
        screen.awaitReady()
        screen.fixture.assertRemoteCalls()
    }

    @Test fun aBlockedNetworkEndsTheRequestAndClearsPreviousResults() = withScreen { screen, _ ->
        screen.startReady()
        screen.gateway.setText(GATEWAY)
        screen.tap(R.string.enet_start)
        screen.await { screen.find(R.string.review_profile) != null }
        screen.deliver { it.onBlockedStatusChanged(screen.network, true) }
        screen.deliver { it.onBlockedStatusChanged(screen.network, false) }
        assertTrue(screen.gateway.text.isNullOrEmpty())
        assertNull(screen.find(R.string.review_profile))
        assertNull(screen.find(R.string.report))
        assertNull(screen.connectivity.activeRequest)
        assertFalse(screen.identify.isEnabled)
        screen.fixture.assertRemoteCalls(identify = 1)
    }

    @Test fun lateIpv4EnablesTheExplicitIdentificationAction() = withScreen { screen, _ ->
        screen.startWithoutIpv4()
        screen.await { screen.find(R.string.no_ip) != null }
        assertFalse(screen.findGateway.isEnabled)
        assertFalse(screen.identify.isEnabled)
        assertEquals(0, screen.binds.get())
        screen.fixture.assertRemoteCalls()

        screen.changeLink(properties(LOCAL_IP))
        screen.awaitReady()
        assertTrue(screen.binds.get() > 0)
        screen.fixture.assertRemoteCalls()

        screen.gateway.setText(GATEWAY)
        screen.tap(R.string.enet_start)
        screen.await { screen.find(R.string.review_profile) != null }
        screen.fixture.assertRemoteCalls(identify = 1)
    }

    @Test fun sameNetworkWithChangedAddressClearsTheSuggestedGateway() = withScreen { screen, _ ->
        screen.startReady()
        screen.tap(R.string.find_gateway)
        screen.fixture.assertRemoteCalls()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        screen.await { screen.find(R.string.suggested) != null }
        assertEquals(GATEWAY, screen.gateway.text.toString())
        screen.fixture.assertRemoteCalls(discover = 1)

        screen.changeLink(properties(LOCAL_IP))
        assertEquals(GATEWAY, screen.gateway.text.toString())
        assertNotNull(screen.find(R.string.suggested))

        screen.changeLink(properties(SECOND_IP))
        screen.await { screen.gateway.text.isNullOrEmpty() }
        assertNull(screen.find(R.string.suggested))
        assertNull(screen.find(R.string.review_profile))
        assertEquals(1, screen.connectivity.requests.size)
        screen.fixture.assertRemoteCalls(discover = 1)
    }

    @Test fun sameNetworkChangeDiscardsAnInFlightResultEvenWhenAddressReturns() = withScreen { screen, _ ->
        screen.startReady()
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        screen.fixture.beforeIdentity = {
            started.countDown()
            check(finish.await(8, TimeUnit.SECONDS))
        }
        try {
            screen.gateway.setText(GATEWAY)
            screen.tap(R.string.enet_start)
            assertTrue("Identification did not reach the fixture", started.await(5, TimeUnit.SECONDS))
            screen.changeLink(properties(SECOND_IP))
            screen.changeLink(properties(LOCAL_IP))
        } finally {
            finish.countDown()
        }
        screen.awaitIdle()
        assertTrue(screen.gateway.text.isNullOrEmpty())
        assertNull(screen.find(R.string.review_profile))
        assertNull(screen.find(R.string.report_classic))
        screen.fixture.assertRemoteCalls(identify = 1)
    }

    @Test fun lossRejectsLateIpv4FromTheClosedRequest() = withScreen { screen, _ ->
        screen.startWithoutIpv4()
        screen.await { screen.find(R.string.no_ip) != null }
        screen.deliver { it.onLost(screen.network) }
        assertNull(screen.connectivity.activeRequest)

        screen.changeLink(properties(LOCAL_IP))
        assertNotNull(screen.find(R.string.lease_lost))
        assertFalse(screen.findGateway.isEnabled)
        assertFalse(screen.identify.isEnabled)
        assertNull(screen.find(R.string.review_profile))
        screen.assertNoLateCheck()
    }

    @Test fun stoppingRejectsLateIpv4FromTheClosedRequest() = withScreen { screen, stop ->
        screen.startWithoutIpv4()
        screen.await { screen.find(R.string.no_ip) != null }
        stop()
        assertNull(screen.connectivity.activeRequest)

        screen.changeLink(properties(LOCAL_IP))
        screen.assertNoLateCheck()
    }

    private fun withScreen(test: (Screen, stop: () -> Unit) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        var stopped = false
        try {
            val screen = Screen(controller.get())
            screen.tap(R.string.enet)
            test(screen) {
                controller.pause().stop()
                stopped = true
            }
        } finally {
            if (!stopped) controller.pause().stop()
            controller.destroy()
        }
    }

    private class Screen(private val activity: ProfileActivity) {
        val fixture = Fixture()
        val binds = AtomicInteger()
        val network = ShadowNetwork.newInstance(41)
        val connectivity: EthernetLeaseConnectivity = Shadow.extract(
            activity.getSystemService(ConnectivityManager::class.java)
        )
        val gateway get() = texts().filterIsInstance<EditText>().single()
        val findGateway get() = requireNotNull(find(R.string.find_gateway))
        val identify get() = requireNotNull(find(R.string.enet_start))
        private val request get() = connectivity.requests.single()
        private val running = StudioDiagnostics::class.java.getDeclaredField("running").apply {
            isAccessible = true
        }

        init {
            activity.diagnostics = fixture
            activity.localEthernetBind = { selected, _ ->
                assertEquals(network, selected)
                binds.incrementAndGet()
            }
            connectivity.clearAllNetworks()
            connectivity.addNetwork(network, ShadowNetworkInfo.newInstance(
                NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_ETHERNET, 0, true, true
            ))
            val capabilities = ShadowNetworkCapabilities.newInstance()
            shadowOf(capabilities).apply {
                addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                addCapability(NetworkCapabilities.NET_CAPABILITY_TRUSTED)
                addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            }
            connectivity.setNetworkCapabilities(network, capabilities)
        }

        fun startWithoutIpv4() = start(properties())

        fun startStatic() {
            val link = properties(LOCAL_IP).apply {
                addRoute(RouteInfo::class.java.getConstructor(
                    IpPrefix::class.java, InetAddress::class.java, String::class.java
                ).newInstance(IpPrefix(InetAddress.getByName("0.0.0.0"), 0),
                    InetAddress.getByName(Probe.HOST), INTERFACE_NAME))
            }
            start(link)
            await { find(R.string.lease_manual) != null }
        }

        fun startReady() {
            start(properties(LOCAL_IP))
            changeLink(properties(LOCAL_IP))
            awaitReady()
            fixture.assertRemoteCalls()
        }

        private fun start(link: LinkProperties) {
            connectivity.setLinkProperties(network, link)
            tap(R.string.lease_start)
            request.deliverAvailable(network)
        }

        fun changeLink(link: LinkProperties) {
            connectivity.setLinkProperties(network, link)
            deliver { it.onLinkPropertiesChanged(network, link) }
        }

        fun deliver(notify: (ConnectivityManager.NetworkCallback) -> Unit) {
            request.handler.post { notify(request.callback) }
            shadowOf(request.handler.looper).idle()
        }

        fun awaitReady() = await { findGateway.isEnabled && identify.isEnabled }

        fun awaitIdle() = await { !running.getBoolean(activity) }

        fun assertNoLateCheck() {
            awaitIdle()
            assertEquals(0, binds.get())
            fixture.assertRemoteCalls()
            assertEquals(listOf(request.callback), connectivity.releases)
        }

        fun await(condition: () -> Boolean) {
            repeat(800) {
                shadowOf(Looper.getMainLooper()).idle()
                if (condition()) return
                Thread.sleep(10)
            }
            fail("Ethernet screen did not reach the expected state")
        }

        fun find(id: Int) = texts().firstOrNull { it.text.toString() == activity.getString(id) }

        fun tap(id: Int) {
            val button = requireNotNull(find(id)) { activity.getString(id) }
            assertTrue(button.isEnabled)
            assertTrue(button.performClick())
        }

        private fun texts(view: View = activity.window.decorView): Sequence<TextView> =
            when {
                view.visibility != View.VISIBLE -> emptySequence()
                view is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
                view is TextView -> sequenceOf(view)
                else -> emptySequence()
            }
    }

    private class Fixture : Diagnostics {
        private val discoveries = AtomicInteger()
        private val identifications = AtomicInteger()
        var beforeIdentity = {}

        override fun checkLocalLink() = Unit

        override fun discover(): String {
            discoveries.incrementAndGet()
            return GATEWAY
        }

        override fun identify(gateway: String): EnetIdentity {
            assertEquals(GATEWAY, gateway)
            identifications.incrementAndGet()
            beforeIdentity()
            val payload = "HU_NBT".toByteArray(Charsets.US_ASCII)
            val reply = ByteArrayOutputStream()
            DataOutputStream(reply).use { frames ->
                frames.writeInt(5 + payload.size)
                frames.writeShort(1)
                frames.write(byteArrayOf(0x63, 0xf4.toByte(), 0x62, 0xf1.toByte(), 0x97.toByte()))
                frames.write(payload)
            }
            return EnetIdentity.identify(reply.toByteArray().inputStream(), ByteArrayOutputStream())
        }

        override fun available() = error("Unexpected SSH check")
        override fun inspect(pin: String, password: ByteArray) = error("Unexpected SSH inspection")

        fun assertRemoteCalls(discover: Int = 0, identify: Int = 0) {
            assertEquals(discover, discoveries.get())
            assertEquals(identify, identifications.get())
        }
    }

    private companion object {
        const val GATEWAY = "169.254.5.8"
        const val LOCAL_IP = "169.254.250.250"
        const val SECOND_IP = "169.254.250.251"
        const val INTERFACE_NAME = "fixture"

        fun properties(ip: String? = null) = LinkProperties().apply {
            interfaceName = INTERFACE_NAME
            if (ip != null) {
                val address = InetAddress.getByName(ip)
                val local = LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
                    .newInstance(address, 16)
                setLinkAddresses(listOf(local))
                val directRoute = RouteInfo::class.java.getConstructor(
                    IpPrefix::class.java, InetAddress::class.java, String::class.java
                ).newInstance(IpPrefix(address, 16), null, INTERFACE_NAME)
                addRoute(directRoute)
            }
        }
    }
}
