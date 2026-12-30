// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.RouteInfo
import com.jcraft.jsch.JSchException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.nio.file.Files
import javax.net.SocketFactory

/** Only the Android routing layer is replaced. No actual Ethernet or device address can be used. */
@Implements(Network::class)
class TestEthernet : ShadowNetwork() {
    companion object { var port = 0 }
    @Implementation fun getSocketFactory(): SocketFactory = LocalOnly()
    class LocalOnly : SocketFactory() {
        override fun createSocket(): Socket = object : Socket() {
            override fun connect(endpoint: SocketAddress, timeout: Int) {
                val requested = endpoint as InetSocketAddress
                check(requested.address.hostAddress == Probe.HOST && requested.port == 22 && portForTest() > 0)
                super.connect(InetSocketAddress("127.0.0.1",portForTest()),timeout)
                check(inetAddress.isLoopbackAddress)
            }
            private fun portForTest() = TestEthernet.port
        }
        override fun createSocket(h: String, p: Int): Socket = error("not in fixture")
        override fun createSocket(h: InetAddress, p: Int): Socket = error("not in fixture")
        override fun createSocket(h: String, p: Int,l: InetAddress,q: Int): Socket = error("not in fixture")
        override fun createSocket(h: InetAddress,p: Int,l: InetAddress,q: Int): Socket = error("not in fixture")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [TestEthernet::class])
class EthernetLoopbackTest {
    @get:Rule val temporary = TemporaryFolder()

    @Suppress("DEPRECATION")
    private fun wired(): ConnectivityManager {
        val cm = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        val network = cm.allNetworks.first()
        check(network.socketFactory is TestEthernet.LocalOnly)
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        shadowOf(cm).setNetworkCapabilities(network,caps)
        val link = LinkProperties()
        LinkProperties::class.java.getMethod("setInterfaceName",String::class.java).invoke(link,"fixture")
        LinkProperties::class.java.getMethod("addLinkAddress",LinkAddress::class.java)
            .invoke(link,LinkAddress::class.java.getConstructor(InetAddress::class.java,Integer.TYPE)
                .newInstance(InetAddress.getByName("169.254.5.8"),16))
        val route = RouteInfo::class.java.getConstructor(IpPrefix::class.java,InetAddress::class.java,
            String::class.java).newInstance(IpPrefix(InetAddress.getByName("169.254.0.0"),16),null,"fixture")
        LinkProperties::class.java.getMethod("addRoute",RouteInfo::class.java).invoke(link,route)
        shadowOf(cm).setLinkProperties(network,link)
        return cm
    }

    @Test fun realSshAndRefusal() {
        val cm = wired()
        LoopbackRig(temporary.newFolder().toPath()).use { fixture ->
            TestEthernet.port = fixture.port()
            val before = RestoreProof.Snapshot(fixture.disk.root,true)
            val bad = Evidence()
            assertThrows(JSchException::class.java) {
                EthernetReader(cm,bad).inspect("SHA256:"+"a".repeat(43),fixture.password())
            }
            assertEquals(false,bad.key)
            assertEquals(0,fixture.attempts.get())
            val refused = Evidence()
            assertThrows(JSchException::class.java) {
                EthernetReader(cm,refused).inspect(fixture.pin,byteArrayOf(1))
            }
            assertEquals(true,refused.key)
            assertNull(refused.authenticated)
            assertTrue(fixture.reads.isEmpty())
            fixture.version("NBTevo_Z99999Z")
            assertThrows(Probe.Unapproved::class.java) {
                EthernetReader(cm,Evidence()).inspect(fixture.pin,fixture.password())
            }
            before.same(fixture.disk.root)
            fixture.version(Probe.CANDIDATE)
            fixture.reads.clear()
            val evidence = Evidence()
            EthernetReader(cm,evidence).inspect(fixture.pin,fixture.password())
            assertEquals(true,evidence.key)
            assertEquals(true,evidence.authenticated)
            assertEquals(Probe.CANDIDATE,evidence.version)
            assertEquals(Probe.Query.values().toSet(),fixture.reads.toSet())
            assertEquals(Probe.Query.values().size,fixture.reads.size)
            evidence.reason = Evidence.Reason.HARDWARE_UNPROVEN
            val report = org.json.JSONObject(evidence.json("0.1.0-beta.3-lab",34,true))
            assertFalse(report.getBoolean("installAllowed"))
            assertTrue(report.isNull("HWEL"))
            assertEquals(190000L,report.getLong("freeKiB"))
            before.same(fixture.disk.root)
        }
    }
}
