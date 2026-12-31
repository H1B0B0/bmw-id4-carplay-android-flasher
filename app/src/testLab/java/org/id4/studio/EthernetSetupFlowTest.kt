// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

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
import android.widget.EditText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [TestEthernet::class])
class EthernetSetupFlowTest {
    @Test fun directIdentificationCannotSkipTheLocalInternetCheck() {
        wired("169.254.250.250", 16)
        val cm = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        val network = ShadowNetwork.newInstance(41)
        val caps = requireNotNull(cm.getNetworkCapabilities(network))
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(network, caps)
        withScreen { screen ->
            screen.tap(R.string.enet)
            screen.enterGateway("169.254.3.8")
            screen.tap(R.string.enet_start)
            screen.await(R.string.link_internet_declared)
            assertFalse(requireNotNull(screen.find(R.string.enet_start)).isEnabled)
            assertFalse(requireNotNull(screen.find(R.string.find_gateway)).isEnabled)
            assertNull(screen.find(R.string.review_profile))
        }
    }

    @Test fun immediateCheckRejectsAnIndirectRouteOrSecondAddressAndPinsTheLink() {
        val cm = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        val network = ShadowNetwork.newInstance(41)
        wired("169.254.250.250", 16)
        val before = requireNotNull(EthernetSetup.inspectNow(cm) { _, _ -> }.verified)
        assertTrue(EthernetSetup.matches(cm, network, before))
        val link = requireNotNull(cm.getLinkProperties(network))
        val route = RouteInfo::class.java.getConstructor(
            IpPrefix::class.java, InetAddress::class.java, String::class.java
        ).newInstance(IpPrefix(InetAddress.getByName("169.254.3.0"), 24),
            InetAddress.getByName("169.254.1.1"), "fixture")
        LinkProperties::class.java.getMethod("addRoute", RouteInfo::class.java).invoke(link, route)
        shadowOf(cm).setLinkProperties(network, link)
        assertFalse(EthernetSetup.matches(cm, network, before))
        assertEquals(R.string.link_shared, EthernetSetup.inspectNow(cm) { _, _ -> fail() }.message)
        wired("169.254.250.250", 16)
        val two = requireNotNull(cm.getLinkProperties(network))
        LinkProperties::class.java.getMethod("addLinkAddress", LinkAddress::class.java).invoke(
            two, LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
                .newInstance(InetAddress.getByName("169.254.5.8"), 16)
        )
        shadowOf(cm).setLinkProperties(network, two)
        assertEquals(R.string.link_shared, EthernetSetup.inspectNow(cm) { _, _ -> fail() }.message)
        shadowOf(cm).clearAllNetworks()
        assertEquals(R.string.no_adapter, EthernetSetup.inspectNow(cm) { _, _ -> fail() }.message)
    }

    @Test fun readerChecksTheRequestedNetworkAndRejectsLateReleaseWithoutTraffic() {
        wired("169.254.250.250", 16)
        val cm = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        var selected: android.net.Network? = ShadowNetwork.newInstance(41)
        val reader = EthernetReader(cm, Evidence()) { actual -> actual == selected }
        reader.checkLocalLink()
        selected = ShadowNetwork.newInstance(42)
        assertEquals(R.string.bad_link, assertThrows(LinkIssue::class.java) {
            reader.checkLocalLink()
        }.reason)
        selected = null
        assertEquals(R.string.bad_link, assertThrows(LinkIssue::class.java) {
            reader.checkLocalLink()
        }.reason)
        // Existing callers without a screen-owned request keep the original behaviour.
        EthernetReader(cm, Evidence()).checkLocalLink()
    }

    @Test fun refusesTheHeadUnitAddressInTheDiagnosticGatewayField() {
        withScreen { screen ->
            screen.tap(R.string.enet)
            screen.enterGateway("169.254.199.99")
            screen.tap(R.string.enet_start)
            screen.await(R.string.link_headunit)
            assertNull(screen.find(R.string.review_profile))
            assertNull(shadowOf(screen.activity).nextStartedActivity)
        }
    }

    @Test fun bindIsLocalAndReadinessRequiresTheSameNetworkAndAddressAfterwards() {
        wired("169.254.250.250", 16)
        val cm = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        var calls = 0
        val good = EthernetSetup.inspect(cm) { network, ip ->
            assertEquals(ShadowNetwork.newInstance(41), network)
            assertEquals("169.254.250.250", ip.hostAddress)
            calls++
        }
        assertEquals(1, calls)
        assertEquals(R.string.link_ready, good.message)
        assertEquals(R.string.link_bound, good.localBind)
        assertNull(good.issue)
        val broken = EthernetSetup.inspect(cm) { _, _ -> throw java.net.BindException() }
        assertEquals(R.string.link_bind_failed, broken.message)
        assertEquals(R.string.bad_link, broken.issue)
        val replaced = EthernetSetup.inspect(cm) { _, _ -> wired("169.254.250.251", 16) }
        assertEquals(R.string.bad_link, replaced.message)
        assertNull(replaced.localBind)
    }

    @Test fun rejectsSharedAddressesConflictsAndUnrelatedDefaultRoutesBeforeBind() {
        val cm = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        fun verify(expected: Int) {
            val result = EthernetSetup.inspect(cm) { _, _ -> fail("Unexpected local bind") }
            assertEquals(expected, result.message)
            assertNotNull(result.issue)
        }
        wired("192.168.42.1", 24)
        verify(R.string.link_wrong_ip)
        wired("169.254.199.99", 16)
        verify(R.string.link_conflict)
        wired("169.254.250.250", 16, defaultGateway = "169.254.12.1")
        verify(R.string.link_shared)
    }

    @Test fun quickLinkExplainsWrongPrefixAndOnlyOpensSettingsOnTap() {
        wired("169.254.5.8", 24)
        withScreen { screen ->
            screen.tap(R.string.quick_link)
            screen.await(R.string.link_prefix)
            assertNull(screen.find(R.string.link_ready))
            screen.checkSettingsAction()
        }
    }

    @Test fun quickLinkDoesNotMarkTheStaticNbtDefaultRouteReady() {
        wired("169.254.250.250", 16, defaultGateway = "169.254.199.99")
        withScreen { screen ->
            screen.tap(R.string.quick_link)
            screen.await(R.string.link_nbt_default)
            assertNull(screen.find(R.string.link_ready))
            assertNull(shadowOf(screen.activity).nextStartedActivity)
        }
    }

    @Test fun enetLinkSeparatesWrongPrefixFromMissingIpv4AndOffersSettings() {
        wired("169.254.5.8", 24)
        withScreen { screen ->
            screen.tap(R.string.enet)
            screen.tap(R.string.link)
            screen.await(R.string.link_prefix)
            assertNull(screen.find(R.string.no_ip))
            assertNotNull(screen.find(R.string.direct_only))
            screen.checkSettingsAction()
        }
    }

    @Suppress("DEPRECATION")
    private fun wired(localIp: String, prefixLength: Int, defaultGateway: String? = null) {
        val cm = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        val network = ShadowNetwork.newInstance(41)
        val manager = shadowOf(cm)
        manager.clearAllNetworks()
        manager.addNetwork(network, ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_ETHERNET, 0, true, true
        ))
        check(network.socketFactory is TestEthernet.LocalOnly)
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        manager.setNetworkCapabilities(network, capabilities)

        val link = LinkProperties()
        val interfaceName = "fixture"
        val address = InetAddress.getByName(localIp)
        val route = RouteInfo::class.java.getConstructor(
            IpPrefix::class.java, InetAddress::class.java, String::class.java
        )
        val addRoute = LinkProperties::class.java.getMethod("addRoute", RouteInfo::class.java)
        LinkProperties::class.java.getMethod("setInterfaceName", String::class.java).invoke(link, interfaceName)
        LinkProperties::class.java.getMethod("addLinkAddress", LinkAddress::class.java).invoke(
            link, LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
                .newInstance(address, prefixLength)
        )
        addRoute.invoke(link, route.newInstance(IpPrefix(address, prefixLength), null, interfaceName))
        if (defaultGateway != null) {
            val defaultPrefix = IpPrefix(InetAddress.getByName("0.0.0.0"), 0)
            addRoute.invoke(link, route.newInstance(defaultPrefix, InetAddress.getByName(defaultGateway), interfaceName))
        }
        manager.setLinkProperties(network, link)
    }

    private fun withScreen(test: (Screen) -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            test(Screen(controller.get()))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Screen(val activity: ProfileActivity) {
        fun enterGateway(value: String) {
            texts(activity.window.decorView).filterIsInstance<EditText>().single().setText(value)
        }

        fun find(id: Int) = texts(activity.window.decorView)
            .firstOrNull { it.text.toString() == activity.getString(id) }

        fun tap(id: Int) {
            val button = texts(activity.window.decorView).firstOrNull {
                it.isClickable && it.text.toString() == activity.getString(id)
            }
            assertTrue(requireNotNull(button) { activity.getString(id) }.performClick())
        }

        fun await(id: Int) {
            repeat(1000) {
                shadowOf(Looper.getMainLooper()).idle()
                if (find(id) != null) return
                Thread.sleep(10)
            }
            fail("Missing ${activity.getString(id)}")
        }

        fun checkSettingsAction() {
            val launched = shadowOf(activity)
            assertNull(launched.nextStartedActivity)
            tap(R.string.link_settings)
            assertEquals(Settings.ACTION_WIRELESS_SETTINGS, launched.nextStartedActivity?.action)
            assertNull(launched.nextStartedActivity)
        }

        private fun texts(view: View): Sequence<TextView> = when {
            view.visibility != View.VISIBLE -> emptySequence()
            view is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
            view is TextView -> sequenceOf(view)
            else -> emptySequence()
        }
    }
}
