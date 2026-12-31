// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities.*
import android.net.NetworkInfo
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger
import org.id4.studio.LinkSummary.Detail
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@Suppress("DEPRECATION")
class CableRouteRegressionTest {
    @Test fun failedSharedCableIsolationIsNotReportedAsInvalidIpv4() {
        checkLink("10.44.23.7", Detail.ISOLATION, R.string.cable_isolate, "ROUTE", "PRIVATE_10")
    }

    @Test fun missingSharedCableRouteIsNotReportedAsInvalidIpv4() {
        checkLink("10.44.23.7", Detail.CABLE_ROUTE, R.string.cable_route, "ROUTE", "PRIVATE_10")
    }

    @Test fun sharedCableDetailsStayDistinctWithoutPermittingDiscovery() {
        for ((detail, message) in listOf(
            Detail.NET_METADATA to R.string.cable_net_metadata,
            Detail.NET_VPN to R.string.cable_net_vpn,
            Detail.NET_TRANSPORT to R.string.cable_net_transport,
            Detail.NET_DUPLICATE to R.string.cable_net_duplicate,
            Detail.NET_ETH_INTERNET to R.string.cable_net_internet,
            Detail.NET_MODEM to R.string.cable_net_modem,
            Detail.NET_MOBILE_ADDRESS to R.string.cable_mobile_address,
            Detail.NET_MOBILE_MISMATCH to R.string.cable_mobile_mismatch,
            Detail.NET_MOBILE_ROUTE to R.string.cable_mobile_route,
            Detail.NET_BOUND to R.string.cable_net_bound,
            Detail.NET_DEFAULT to R.string.cable_net_default
        )) checkLink("10.44.23.7", detail, message, "ROUTE", "PRIVATE_10")
    }

    @Test fun ethernetCapabilityRefusalsDisplayAndExportDistinctReasons() {
        for ((detail, message) in listOf(
            Detail.NET_ETH_VALIDATED to R.string.cable_eth_validated,
            Detail.NET_ETH_LOCAL_VALIDATED to R.string.cable_eth_local_validated,
            Detail.NET_ETH_CAPTIVE_PORTAL to R.string.cable_eth_captive_portal,
            Detail.NET_ETH_BOTH to R.string.cable_eth_both,
        )) checkLink("10.44.23.7", detail, message, "ROUTE", "PRIVATE_10")
    }

    @Test fun wrongRangeWithoutAnEligibleSharedCableRetainsDirectModeHelp() {
        checkLink("192.0.2.7", Detail.DIRECT_ONLY, R.string.direct_only, "IPV4_WRONG_RANGE", "OTHER")
    }

    private fun checkLink(ip: String, detail: Detail, hint: Int, reason: String, range: String) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val activity = controller.get()
            val cm = activity.getSystemService(ConnectivityManager::class.java)
            val manager = shadowOf(cm)
            manager.clearAllNetworks()
            manager.setActiveNetworkInfo(null)
            val network = ShadowNetwork.newInstance(41)
            manager.addNetwork(network, ShadowNetworkInfo.newInstance(
                NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_ETHERNET, 0, true, true
            ))
            val capabilities = ShadowNetworkCapabilities.newInstance()
            shadowOf(capabilities).addTransportType(TRANSPORT_ETHERNET)
            shadowOf(capabilities).addCapability(NET_CAPABILITY_NOT_VPN)
            manager.setNetworkCapabilities(network, capabilities)
            manager.setLinkProperties(network, LinkProperties().apply {
                interfaceName = "eth41"
                val local = LinkAddress::class.java.getConstructor(InetAddress::class.java, Integer.TYPE)
                    .newInstance(InetAddress.getByName(ip), 24)
                setLinkAddresses(listOf(local))
            })

            val cableChecks = AtomicInteger()
            activity.cablePort = object : CablePort {
                override fun check(call: EthernetCall): CableInterface? {
                    call.requireOpen()
                    cableChecks.incrementAndGet()
                    return null
                }

                override fun isolationDetail() = detail
                override fun privateCablePresent() = reason == "ROUTE"
                override fun discover(call: EthernetCall, cable: CableInterface): Inet4Address =
                    error("Discovery must not start during a local check")

                override fun identify(call: EthernetCall, cable: CableInterface, gateway: Inet4Address): EnetIdentity =
                    error("Identification must not start during a local check")
            }

            fun find(id: Int) = texts(activity.window.decorView).firstOrNull { it.text == activity.getString(id) }
            fun tap(id: Int) = assertTrue(requireNotNull(find(id)) { activity.getString(id) }.performClick())
            tap(R.string.enet)
            tap(R.string.link)
            for (attempt in 1..800) {
                shadowOf(Looper.getMainLooper()).idle()
                if (find(hint) != null && find(R.string.report) != null) break
                Thread.sleep(10)
            }
            assertNotNull(activity.getString(hint), find(hint))
            assertFalse(find(R.string.enet_start)?.isEnabled == true)
            assertFalse(find(R.string.find_gateway)?.isEnabled == true)
            assertEquals(if (reason == "ROUTE") 1 else 0, cableChecks.get())
            if (reason == "ROUTE") assertNull(find(R.string.link_manual))
            tap(R.string.report)
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            val body = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
            val report = JSONObject(body.substring(body.indexOf('{')))
            assertEquals("id4-compatibility/2", report.getString("schema"))
            assertEquals(reason, report.getString("reason"))
            assertEquals(detail.name, report.getString("networkDetail"))
            assertEquals(range, report.getString("ipv4Range"))
            assertEquals(24, report.getInt("ipv4Prefix"))
            assertTrue(report.getBoolean("ethernet"))
            assertFalse(report.getBoolean("route"))
            assertFalse(report.getBoolean("installAllowed"))
            assertEquals("UNKNOWN", report.getString("type"))
            assertEquals("INSUFFICIENT", report.getString("evidence"))
            assertTrue(report.isNull("firmware"))
            assertTrue(report.isNull("sshGreeting"))
            assertTrue(report.isNull("authenticated"))
            assertFalse(body.contains(ip))
            assertFalse(body.contains("eth41"))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun texts(view: View): Sequence<TextView> = when {
        view.visibility != View.VISIBLE -> emptySequence()
        view is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
        view is TextView -> sequenceOf(view)
        else -> emptySequence()
    }
}
