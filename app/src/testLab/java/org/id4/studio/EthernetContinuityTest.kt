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
import java.net.BindException
import java.net.InetAddress
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EthernetContinuityTest {
    private val cm get() = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
    private val manager get() = shadowOf(cm)

    @Before fun clearNetworks() {
        manager.clearAllNetworks()
    }

    @Test fun comparisonTracksIpChangesAndTheOriginalSnapshot() {
        val selected = addNetwork(41)
        val verified = verify(selected)
        assertTrue(EthernetSetup.matches(cm, selected, verified))
        manager.setLinkProperties(selected, properties(ip = "169.254.250.251"))
        assertFalse(EthernetSetup.matches(cm, selected, verified))
        manager.setLinkProperties(selected, properties())
        assertTrue(EthernetSetup.matches(cm, selected, verified))
    }

    @Test fun detectsAnAddedDirectRouteOnTheSameNetwork() {
        val selected = addNetwork(41)
        val verified = verify(selected)
        val updated = properties().apply { addRoute(route("169.254.32.0", 24)) }
        manager.setLinkProperties(selected, updated)
        assertFalse(EthernetSetup.matches(cm, selected, verified))
    }

    @Test fun detectsAnInterfaceChangeAtTheSameAddress() {
        val selected = addNetwork(41)
        val verified = verify(selected)
        manager.setLinkProperties(selected, properties(name = "other"))
        assertFalse(EthernetSetup.matches(cm, selected, verified))
    }

    @Test fun detectsAnInternetCapabilityChangeAtTheSameAddress() {
        val selected = addNetwork(41)
        val verified = verify(selected)
        manager.setNetworkCapabilities(selected, capabilities(internet = true))
        assertFalse(EthernetSetup.matches(cm, selected, verified))
    }

    @Test fun rejectsASecondAdapterAndAReplacementWithTheSameAddress() {
        val selected = addNetwork(41)
        val verified = verify(selected)
        val other = addNetwork(42)
        assertFalse(EthernetSetup.matches(cm, selected, verified))
        manager.clearAllNetworks()
        addNetwork(42)
        assertFalse(EthernetSetup.matches(cm, selected, verified))
        assertFalse(EthernetSetup.matches(cm, other, verified))
    }

    @Test fun neverPublishesAReferenceWithoutAStableSuccessfulBind() {
        val selected = addNetwork(41)
        val failed = EthernetSetup.inspectSelected(cm, selected) { _, _ -> throw BindException() }
        assertEquals(R.string.link_bind_failed, failed.message)
        assertNull(failed.verified)
        val changed = EthernetSetup.inspectSelected(cm, selected) { _, _ ->
            manager.setLinkProperties(selected, properties(ip = "169.254.250.251"))
        }
        assertEquals(R.string.bad_link, changed.message)
        assertNull(changed.verified)
        manager.setNetworkCapabilities(selected, capabilities(internet = true))
        val informational = EthernetSetup.inspectSelected(cm, selected) { _, _ -> }
        assertEquals(R.string.link_internet_declared, informational.message)
        assertNull(informational.verified)
    }

    private fun verify(network: Network): EthernetSetup.Verified {
        val ready = EthernetSetup.inspectSelected(cm, network) { _, _ -> }
        assertEquals(R.string.link_ready, ready.message)
        assertEquals(R.string.link_bound, ready.localBind)
        return requireNotNull(ready.verified)
    }

    @Suppress("DEPRECATION")
    private fun addNetwork(id: Int): Network {
        val network = ShadowNetwork.newInstance(id)
        manager.addNetwork(network, ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_ETHERNET, 0, true, true
        ))
        manager.setNetworkCapabilities(network, capabilities())
        manager.setLinkProperties(network, properties())
        return network
    }

    private fun capabilities(internet: Boolean = false) = ShadowNetworkCapabilities.newInstance().also { caps ->
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        if (internet) shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun properties(ip: String = "169.254.250.250", name: String = "fixture") =
        LinkProperties().apply {
            interfaceName = name
            setLinkAddresses(listOf(
                LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
                    .newInstance(InetAddress.getByName(ip), 16)
            ))
            addRoute(route("169.254.0.0", 16, name))
        }

    private fun route(ip: String, prefixLength: Int, name: String = "fixture") =
        RouteInfo::class.java.getConstructor(IpPrefix::class.java, InetAddress::class.java, String::class.java)
            .newInstance(IpPrefix(InetAddress.getByName(ip), prefixLength), null, name)
}
