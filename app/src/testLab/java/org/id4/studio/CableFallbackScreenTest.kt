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
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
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
class CableFallbackScreenTest {
    @Test fun connectFindsLateTetherWithoutASecondNetworkRequestOrDiscovery() = screen {
        candidate = { cable.copy(pinRequired = true, localOnly = true) }
        simulateDelayedSharing()
        await { find(R.string.cable_local_verified) != null }
        assertEquals(listOf(false), checks)
        assertEquals(1, connectivity.requests.size)
        assertNull(connectivity.activeRequest)
        assertNull(find(R.string.find_gateway))
        assertNull(find(R.string.enet_start))
        assertEquals(0, discoveries.get() + identifications.get())
    }

    @Test fun latePrivateAddressMustStillPassTheIsolationCheck() = screen {
        candidate = { null }
        simulateDelayedSharing()
        await { find(R.string.cable_isolate) != null }
        assertRefused()
        assertEquals(1, connectivity.requests.size)
        assertNull(connectivity.activeRequest)
    }

    @Test fun localValidationOnLateEthernetStopsAfterTheSecondLocalCheck() = screen {
        startDirect()
        candidate = { cable.copy(pinRequired = true, localOnly = true) }
        changeToPrivate()
        await { find(R.string.cable_local_verified) != null }
        assertTrue(checks.indexOf(true) in 0 until checks.indexOf(false))
        assertNull(connectivity.activeRequest)
        assertNotNull(find(R.string.report))
        assertNull(find(R.string.find_gateway))
        assertNull(find(R.string.enet_start))
        assertEquals(0, discoveries.get() + identifications.get())
    }

    @Test fun localValidationCannotTurnIntoDiscoveryAfterLeaseRelease() = screen {
        startDirect()
        candidate = { leased -> cable.copy(pinRequired = true, localOnly = leased) }
        changeToPrivate()
        await { checks.contains(false) }
        assertRefused()
    }

    @Test fun latePrivateAddressRequiresNewCableCheckAndExplicitDiscovery() = screen {
        startDirect()
        changeToPrivate()
        await { find(R.string.cable_ready) != null }

        assertEquals(listOf(request.callback), connectivity.releases)
        assertNull(connectivity.activeRequest)
        assertTrue(checks.indexOf(true) in 0 until checks.indexOf(false))
        assertEquals(0, discoveries.get())
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        assertEquals(activity.getString(R.string.ask_once),
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).text.toString())
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        await { find(R.string.enet_start) != null }
        assertEquals(1, discoveries.get())
        assertEquals(0, identifications.get())
    }

    @Test fun checkRejectsAnotherAndroidNetwork() = screen {
        startDirect()
        candidate = { cable.copy(network = ShadowNetwork.newInstance(43)) }
        changeToPrivate()
        assertRefused()
    }

    @Test fun checkRejectsAnotherAddressOnTheSelectedNetwork() = screen {
        startDirect()
        candidate = { cable.copy(local = ipv4("10.77.42.9")) }
        changeToPrivate()
        assertRefused()
    }

    @Test fun failedIsolationCheckCannotStartDiscovery() = screen {
        startDirect()
        candidate = { null }
        changeToPrivate()
        assertRefused()
    }

    @Test fun changeAfterLeaseReleaseCannotStartDiscovery() = screen {
        startDirect()
        candidate = { leased -> if (leased) cable else cable.copy(index = 7) }
        changeToPrivate()
        await { checks.contains(false) }
        assertRefused()
        assertEquals(listOf(request.callback), connectivity.releases)
    }

    private fun screen(test: Screen.() -> Unit) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            Screen(controller.get()).test()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Screen(val activity: ProfileActivity) {
        private val manager = activity.getSystemService(ConnectivityManager::class.java)
        val connectivity: EthernetLeaseConnectivity = Shadow.extract(manager)
        private val network = ShadowNetwork.newInstance(41)
        val cable = CableInterface("eth0", 8, ipv4("10.77.42.8"), ipv4("10.77.42.255"), network)
        val checks = CopyOnWriteArrayList<Boolean>()
        val discoveries = AtomicInteger()
        val identifications = AtomicInteger()
        val request get() = connectivity.requests.single()
        private val running = StudioDiagnostics::class.java.getDeclaredField("running").apply {
            isAccessible = true
        }
        @Volatile private var configured = false
        @Volatile var candidate: (Boolean) -> CableInterface? = { cable }

        init {
            connectivity.clearAllNetworks()
            connectivity.addNetwork(network, ShadowNetworkInfo.newInstance(
                NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_ETHERNET, 0, true, true
            ))
            connectivity.setNetworkCapabilities(network, ShadowNetworkCapabilities.newInstance().also {
                shadowOf(it).apply {
                    addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                    addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    addCapability(NetworkCapabilities.NET_CAPABILITY_TRUSTED)
                    addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
                }
            })
            activity.cablePort = object : CablePort {
                override fun check(call: EthernetCall): CableInterface? {
                    call.requireOpen()
                    if (!configured) return null
                    val leased = connectivity.activeRequest != null
                    checks.add(leased)
                    return candidate(leased)
                }

                override fun privateCablePresent() = configured

                override fun discover(call: EthernetCall, cable: CableInterface): Inet4Address {
                    call.requireOpen()
                    assertEquals(this@Screen.cable, cable)
                    discoveries.incrementAndGet()
                    return ipv4("10.77.42.13")
                }

                override fun identify(
                    call: EthernetCall,
                    cable: CableInterface,
                    gateway: Inet4Address,
                ): EnetIdentity {
                    identifications.incrementAndGet()
                    error("Vehicle identification requires separate consent")
                }
            }
        }

        fun simulateDelayedSharing() {
            tap(R.string.connect_cable)
            await { connectivity.activeRequest != null }
            assertEquals(25_000, request.timeout)
            assertTrue(checks.isEmpty())
            configured = true
            request.deliverTimeout()
        }

        fun startDirect() {
            connectivity.setLinkProperties(network, LinkProperties().apply { interfaceName = cable.name })
            tap(R.string.enet)
            tap(R.string.lease_start)
            request.deliverAvailable(network)
            await { find(R.string.no_ip) != null }
            assertSame(request, connectivity.activeRequest)
            assertEquals(0, discoveries.get())
        }

        fun changeToPrivate() {
            val link = LinkProperties().apply {
                interfaceName = cable.name
                val local = LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
                    .newInstance(cable.local, 24)
                setLinkAddresses(listOf(local))
                val directRoute = RouteInfo::class.java.getConstructor(
                    IpPrefix::class.java, InetAddress::class.java, String::class.java
                ).newInstance(IpPrefix(cable.local, 24), null, cable.name)
                addRoute(directRoute)
            }
            connectivity.setLinkProperties(network, link)
            assertEquals(R.string.link_wrong_ip, EthernetSetup.explain(manager))
            configured = true
            request.handler.post { request.callback.onLinkPropertiesChanged(network, link) }
            shadowOf(request.handler.looper).idle()
        }

        fun assertRefused() {
            await { checks.isNotEmpty() && !running.getBoolean(activity) }
            assertNull(find(R.string.cable_ready))
            assertFalse(find(R.string.find_gateway)?.isEnabled == true)
            assertFalse(find(R.string.enet_start)?.isEnabled == true)
            assertFalse(ShadowDialog.getLatestDialog()?.isShowing == true)
            assertEquals(0, discoveries.get())
            assertEquals(0, identifications.get())
        }

        fun await(condition: () -> Boolean) {
            repeat(800) {
                shadowOf(Looper.getMainLooper()).idle()
                if (condition()) return
                Thread.sleep(10)
            }
            fail("Ethernet screen did not reach the expected state. " +
                "Visible text: ${texts().map { it.text }.toList()}, cable checks: $checks")
        }

        fun find(id: Int) = texts().firstOrNull { it.text.toString() == activity.getString(id) }

        private fun tap(id: Int) {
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

    private companion object {
        fun ipv4(ip: String) = InetAddress.getByName(ip) as Inet4Address
    }
}
