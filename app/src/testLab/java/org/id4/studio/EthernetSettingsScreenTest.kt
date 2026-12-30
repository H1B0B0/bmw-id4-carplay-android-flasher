// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.app.Activity
import android.content.Intent
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.RouteInfo
import android.os.Looper
import android.provider.Settings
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
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import java.net.InetAddress
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [EthernetLeaseConnectivity::class])
class EthernetSettingsScreenTest {
    @Test fun settingsKeepTheSameNetworkAndVerifyTheNewAddressOnlyOnReturn() = withScreen { screen ->
        screen.startWithoutIpv4()
        val settings = screen.openSettings()
        assertSame(screen.request, screen.connectivity.activeRequest)
        screen.changeLink(hasIpv4 = true)
        screen.awaitIdle()
        assertEquals(0, screen.binds.get())
        assertEquals(0, screen.checks.get())
        screen.assertActionsDisabled()

        screen.returnFromSettings(settings)
        screen.await { screen.actionEnabled(R.string.find_gateway) && screen.actionEnabled(R.string.enet_start) }
        assertTrue(screen.binds.get() > 0)
        assertTrue(screen.checks.get() > 0)
        assertFalse(screen.actionEnabled(R.string.lease_settings))
        assertSame(screen.request, screen.connectivity.activeRequest)
        assertEquals(1, screen.connectivity.requests.size)

        screen.stop()
        screen.assertReleased()
    }

    @Test fun returningFromSettingsWithoutAnInterfaceKeepsTheOriginalRequest() = withScreen { screen ->
        assertFalse(screen.actionEnabled(R.string.lease_settings))
        screen.tap(R.string.lease_start)
        val settings = screen.openSettings()
        assertSame(screen.request, screen.connectivity.activeRequest)

        screen.returnFromSettings(settings)
        assertSame(screen.request, screen.connectivity.activeRequest)
        assertEquals(1, screen.connectivity.requests.size)
        assertEquals(0, screen.binds.get())
        screen.assertActionsDisabled()

        screen.stop()
        screen.assertReleased()
    }

    @Test fun requestTimeoutInSettingsDoesNotRestartTheRequestOnReturn() = withScreen { screen ->
        screen.tap(R.string.lease_start)
        val settings = screen.openSettings()
        screen.request.deliverTimeout()
        screen.assertReleased()

        screen.returnFromSettings(settings)
        screen.assertReleased()
        screen.assertActionsDisabled()
        assertFalse(screen.actionEnabled(R.string.lease_settings))
        assertEquals(0, screen.binds.get())
    }

    @Test fun aLostInterfaceInSettingsDoesNotEnableAnyActionOnReturn() = withScreen { screen ->
        screen.startWithoutIpv4()
        val settings = screen.openSettings()
        screen.deliver { it.onLost(screen.network) }
        screen.assertReleased()
        screen.changeLink(hasIpv4 = true)

        screen.returnFromSettings(settings)
        screen.awaitIdle()
        screen.assertReleased()
        screen.assertActionsDisabled()
        assertEquals(0, screen.binds.get())
    }

    @Test fun stayingInSettingsReleasesTheRequestAtTheTwoMinuteLimit() = withScreen { screen ->
        screen.tap(R.string.lease_start)
        val settings = screen.openSettings()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(119))
        assertSame(screen.request, screen.connectivity.activeRequest)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        screen.assertReleased()

        screen.returnFromSettings(settings)
        screen.assertReleased()
        screen.assertActionsDisabled()
        assertEquals(0, screen.binds.get())
    }

    @Test fun destroyingTheStoppedActivityReleasesTheRequestInSettings() = withScreen { screen ->
        screen.tap(R.string.lease_start)
        screen.openSettings()
        assertSame(screen.request, screen.connectivity.activeRequest)
        screen.destroy()
        screen.assertReleased()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))
        screen.assertReleased()
    }

    private fun withScreen(run: (Screen) -> Unit) {
        val screen = Screen(Robolectric.buildActivity(ProfileActivity::class.java).setup())
        try {
            run(screen)
            assertEquals(0, screen.remoteCalls.get())
            assertNull(screen.manager.boundNetworkForProcess)
        } finally {
            screen.destroy()
        }
    }

    private class Screen(private val controller: ActivityController<ProfileActivity>) {
        private val activity = controller.get()
        val manager: ConnectivityManager = activity.getSystemService(ConnectivityManager::class.java)
        val connectivity: EthernetLeaseConnectivity = Shadow.extract(manager)
        val network = ShadowNetwork.newInstance(41)
        val request get() = connectivity.requests.single()
        val binds = AtomicInteger()
        val checks = AtomicInteger()
        val remoteCalls = AtomicInteger()
        private var stopped = false
        private var destroyed = false

        init {
            connectivity.clearAllNetworks()
            activity.diagnostics = object : Diagnostics {
                override fun checkLocalLink() {
                    checks.incrementAndGet()
                }

                private fun unexpected(): Nothing {
                    remoteCalls.incrementAndGet()
                    error("Unexpected remote diagnostic call")
                }

                override fun discover() = unexpected()
                override fun identify(gateway: String) = unexpected()
                override fun available() = unexpected()
                override fun inspect(pin: String, password: ByteArray) = unexpected()
            }
            activity.localEthernetBind = { selected, ip ->
                assertEquals(network, selected)
                assertEquals("169.254.250.250", ip.hostAddress)
                binds.incrementAndGet()
            }
            tap(R.string.enet)
        }

        fun startWithoutIpv4() {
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
            connectivity.setLinkProperties(network, properties(hasIpv4 = false))
            tap(R.string.lease_start)
            request.deliverAvailable(network)
            await { button(R.string.lease_settings)?.isEnabled == true && view(R.string.no_ip) != null }
            assertEquals(0, binds.get())
            assertActionsDisabled()
        }

        fun changeLink(hasIpv4: Boolean) {
            val link = properties(hasIpv4)
            connectivity.setLinkProperties(network, link)
            deliver { it.onLinkPropertiesChanged(network, link) }
        }

        fun deliver(notify: (ConnectivityManager.NetworkCallback) -> Unit) {
            val request = request
            request.handler.post { notify(request.callback) }
            shadowOf(request.handler.looper).idle()
        }

        fun openSettings(): Intent {
            tap(R.string.lease_settings)
            val destination = shadowOf(activity).nextStartedActivityForResult.intent
            assertEquals(Settings.ACTION_WIRELESS_SETTINGS, destination.action)
            stop()
            return destination
        }

        fun returnFromSettings(destination: Intent) {
            controller.restart()
            shadowOf(activity).receiveResult(destination, Activity.RESULT_CANCELED, null)
            controller.resume().visible()
            stopped = false
            shadowOf(Looper.getMainLooper()).idle()
        }

        fun stop() {
            controller.pause().stop()
            stopped = true
        }

        fun destroy() {
            if (destroyed) return
            if (!stopped) stop()
            controller.destroy()
            destroyed = true
        }

        fun assertReleased() {
            assertNull(connectivity.activeRequest)
            assertEquals(1, connectivity.requests.size)
            assertEquals(listOf(request.callback), connectivity.releases)
        }

        fun assertActionsDisabled() {
            assertFalse(actionEnabled(R.string.find_gateway))
            assertFalse(actionEnabled(R.string.enet_start))
        }

        fun awaitIdle() {
            val field = StudioDiagnostics::class.java.getDeclaredField("running").apply { isAccessible = true }
            await { !field.getBoolean(activity) }
        }

        fun await(condition: () -> Boolean) {
            repeat(800) {
                shadowOf(Looper.getMainLooper()).idle()
                if (condition()) return
                Thread.sleep(10)
            }
            fail("Ethernet settings screen did not reach the expected state")
        }

        fun actionEnabled(id: Int) = button(id)?.isEnabled == true

        fun tap(id: Int) {
            val button = requireNotNull(button(id)) { activity.getString(id) }
            assertTrue(button.isEnabled)
            assertTrue(button.performClick())
        }

        private fun view(id: Int) = texts().firstOrNull { it.text.toString() == activity.getString(id) }
        private fun button(id: Int) = texts().firstOrNull {
            it.isClickable && it.text.toString() == activity.getString(id)
        }

        private fun texts(view: View = activity.window.decorView): Sequence<TextView> =
            when {
                view.visibility != View.VISIBLE -> emptySequence()
                view is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
                view is TextView -> sequenceOf(view)
                else -> emptySequence()
            }

        private fun properties(hasIpv4: Boolean) = LinkProperties().apply {
            interfaceName = "fixture"
            if (hasIpv4) {
                val ip = InetAddress.getByName("169.254.250.250")
                val address = LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
                    .newInstance(ip, 16)
                setLinkAddresses(listOf(address))
                val route = RouteInfo::class.java.getConstructor(
                    IpPrefix::class.java, InetAddress::class.java, String::class.java
                ).newInstance(IpPrefix(ip, 16), null, interfaceName)
                addRoute(route)
            }
        }
    }
}
