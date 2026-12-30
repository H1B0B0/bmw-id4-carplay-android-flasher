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
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.content.DialogInterface
import androidx.appcompat.app.AlertDialog
import org.json.JSONObject
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** Only the Android routing layer is replaced. No actual Ethernet or device address can be used. */
@Implements(Network::class)
class TestEthernet : ShadowNetwork() {
    companion object {
        @Volatile var port = 0
        @Volatile var enetPort = 0
    }
    @Implementation fun getSocketFactory(): SocketFactory = LocalOnly()
    class LocalOnly : SocketFactory() {
        override fun createSocket(): Socket = object : Socket() {
            override fun connect(endpoint: SocketAddress, timeout: Int) {
                val requested = endpoint as InetSocketAddress
                val local = when (requested.address.hostAddress to requested.port) {
                    Probe.HOST to 22 -> TestEthernet.port
                    "169.254.2.7" to 6801 -> TestEthernet.enetPort
                    else -> error("Outside loopback test")
                }
                check(local > 0)
                super.connect(InetSocketAddress("127.0.0.1",local),timeout)
                check(inetAddress.isLoopbackAddress)
            }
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
    @get:Rule val temporary = LabFolders()

    @Suppress("DEPRECATION")
    private fun wired(localIp: String? = "169.254.5.8", prefix: Int = 16): ConnectivityManager {
        val cm = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        // A previous Robolectric activity may have created Network with the default shadow.
        val network = ShadowNetwork.newInstance(41)
        shadowOf(cm).clearAllNetworks()
        shadowOf(cm).addNetwork(network, org.robolectric.shadows.ShadowNetworkInfo.newInstance(
            android.net.NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_ETHERNET,
            0, true, true))
        check(network.socketFactory is TestEthernet.LocalOnly)
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        shadowOf(cm).setNetworkCapabilities(network,caps)
        val link = LinkProperties()
        LinkProperties::class.java.getMethod("setInterfaceName",String::class.java).invoke(link,"fixture")
        if (localIp != null) LinkProperties::class.java.getMethod("addLinkAddress",LinkAddress::class.java)
            .invoke(link,LinkAddress::class.java.getConstructor(InetAddress::class.java,Integer.TYPE)
                .newInstance(InetAddress.getByName(localIp),prefix))
        val route = RouteInfo::class.java.getConstructor(IpPrefix::class.java,InetAddress::class.java,
            String::class.java).newInstance(IpPrefix(InetAddress.getByName("169.254.0.0"),16),null,"fixture")
        LinkProperties::class.java.getMethod("addRoute",RouteInfo::class.java).invoke(link,route)
        shadowOf(cm).setLinkProperties(network,link)
        return cm
    }

    @Test @Config(qualifiers = "fr") fun noEthernetNetworkExposedToTheApplication() {
        val cm = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        shadowOf(cm).clearAllNetworks()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val ui = Screen(controller.get())
            ui.tap(R.string.enet)
            ui.tap(R.string.link)
            ui.waitFor(R.string.no_adapter)
            val report = ui.export()
            assertEquals("NO_ADAPTER", report.getString("reason"))
            assertFalse(report.getBoolean("ethernet"))
            assertFalse(report.getBoolean("route"))
            assertEquals("UNKNOWN", report.getString("type"))
            assertTrue(report.isNull("firmware"))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test @Config(qualifiers = "fr") fun enetWithoutUsableLinkLocalAddress() {
        // NO_IPV4 describes the preflight filter, not a proven absence of all IPv4.
        // These are synthetic link properties. Do not send a discovery datagram.
        for ((ip, prefix) in listOf(null to 16, "192.0.2.10" to 24, "169.254.5.8" to 24)) {
            wired(ip, prefix)
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            try {
                val ui = Screen(controller.get())
                ui.tap(R.string.enet)
                ui.tap(R.string.link)
                ui.waitFor(R.string.no_ip)
                val report = ui.export()
                assertEquals("NO_IPV4", report.getString("reason"))
                assertTrue(report.getBoolean("ethernet"))
                assertFalse(report.getBoolean("route"))
                assertEquals("INSUFFICIENT", report.getString("evidence"))
                assertEquals("UNKNOWN", report.getString("type"))
                assertTrue(report.isNull("firmware"))
                if (ip != null) assertFalse(report.toString().contains(ip))
            } finally {
                controller.pause().stop().destroy()
            }
        }
    }

    @Test fun realSshAndRefusal() {
        val cm = wired()
        LoopbackRig(temporary.fresh()).use { fixture ->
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

    // Exercise real buttons, sockets and the document result. No injected Diagnostics implementation.
    private class Screen(val app: MainActivity) {
        fun all(v: View = app.window.decorView): List<View> = if (v is ViewGroup)
            (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else listOf(v)
        fun labels() = all().filterIsInstance<TextView>()
        fun find(id: Int) = labels().firstOrNull { it.text.toString() == app.getString(id) }
        fun tap(id: Int) { requireNotNull(find(id)) { app.getString(id) }.performClick() }
        fun waitFor(id: Int) {
            repeat(1200) {
                shadowOf(android.os.Looper.getMainLooper()).idle()
                if (find(id) != null) return
                Thread.sleep(10)
            }
            fail("Missing " + app.getString(id))
        }
        fun dialog() = ShadowDialog.getLatestDialog() as AlertDialog
        fun message(): String = requireNotNull(dialog().findViewById<TextView>(android.R.id.message))
            .text.toString()
        fun close() {
            dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }

        fun export(): JSONObject {
            tap(R.string.report)
            val preview = message().substringAfter("\n\n")
            close()
            val intent = shadowOf(app).nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_CREATE_DOCUMENT,intent.action)
            assertEquals("application/json",intent.type)
            val uri = Uri.parse("content://test-only/compatibility")
            val out = ByteArrayOutputStream()
            shadowOf(app.contentResolver).registerOutputStream(uri,out)
            shadowOf(app).receiveResult(intent,Activity.RESULT_OK,Intent().setData(uri))
            waitFor(R.string.saved)
            val raw = out.toString("UTF-8")
            assertEquals(preview,raw)
            assertFalse(raw.contains("169.254."))
            assertFalse(raw.contains("SHA256:"))
            val report = JSONObject(raw)
            assertEquals("id4-compatibility/2",report.getString("schema"))
            assertFalse(report.getBoolean("installAllowed"))
            for (field in listOf("activeHmi","HWEL","hmiVersion","SWFL","ramMiB")) {
                assertTrue(report.has(field))
                assertTrue(report.isNull(field))
            }
            return report
        }

        fun enet(family: String, version: String? = null): JSONObject {
            tap(R.string.enet)
            tap(R.string.link)
            waitFor(R.string.route)
            val fields = if (version == null) listOf(0x97 to family)
                else listOf(0x97 to family,0x89 to version)
            ServerSocket(0,1,InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5000
                TestEthernet.enetPort = server.localPort
                val reply = FutureTask<Unit> {
                    server.accept().use { peer ->
                        check(peer.inetAddress.isLoopbackAddress)
                        peer.soTimeout = 5000
                        val input = java.io.DataInputStream(peer.getInputStream())
                        val out = java.io.DataOutputStream(peer.getOutputStream())
                        for ((did,value) in fields) {
                            val request = ByteArray(11)
                            input.readFully(request)
                            assertArrayEquals(byteArrayOf(0,0,0,5,0,1,-12,99,34,-15,did.toByte()),request)
                            val body = value.toByteArray(Charsets.US_ASCII)
                            out.writeInt(body.size+5)
                            out.writeShort(1)
                            out.write(byteArrayOf(99,-12,98,-15,did.toByte()))
                            out.write(body)
                            out.flush()
                        }
                        assertEquals(-1,input.read())
                    }
                }
                Thread(reply).apply { isDaemon = true; start() }
                labels().filterIsInstance<EditText>().single().setText("169.254.2.7")
                tap(R.string.enet_start)
                waitFor(R.string.family_only)
                reply.get(8,TimeUnit.SECONDS)
                TestEthernet.enetPort = 0
            }
            if (version == null) assertNull(find(R.string.read))
            return export()
        }

        fun ssh(rig: LoopbackRig): JSONObject {
            tap(R.string.read)
            tap(R.string.confirm_model)
            tap(R.string.link)
            waitFor(R.string.authorized)
            tap(R.string.authorized)
            waitFor(R.string.inspect)
            val fields = labels().filterIsInstance<EditText>()
            fields[0].setText(rig.pin)
            fields[1].setText(String(rig.password()))
            tap(R.string.inspect)
            assertTrue(fields[1].text.isEmpty())
            waitFor(R.string.closed)
            val showedCandidate = labels().any { it.text.contains(Probe.CANDIDATE) }
            val report = export()
            assertEquals(report.optString("firmware") == Probe.CANDIDATE,showedCandidate)
            assertFalse(report.toString().contains(String(rig.password())))
            return report
        }
    }

    @Test @Config(qualifiers = "fr") fun uiToSavedReportAndOfflinePlan() {
        wired()
        LoopbackRig(temporary.fresh()).use { rig ->
            TestEthernet.port = rig.port()
            val before = RestoreProof.Snapshot(rig.disk.root,true)
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            val ui = Screen(controller.get())
            assertNull(ui.app.diagnostics)
            val classic = ui.enet("HU_NBT")
            assertEquals("CLASSIC",classic.getString("type"))
            assertTrue(classic.isNull("firmware"))
            ui.tap(R.string.home)
            val unknown = ui.enet("HU_UNSUPPORTED")
            assertEquals("UNKNOWN",unknown.getString("type"))
            ui.tap(R.string.home)
            val evo = ui.enet("HU_NBT2",Probe.CANDIDATE)
            assertEquals("EVO",evo.getString("type"))
            assertEquals("UNAUTHENTICATED_ENET",evo.getString("evidence"))
            assertEquals(Probe.CANDIDATE,evo.getString("firmware"))
            assertEquals(0,rig.attempts.get())
            val ssh = ui.ssh(rig)
            assertEquals("PINNED_SSH_PATHS",ssh.getString("evidence"))
            assertEquals("EVO",ssh.getString("type"))
            assertTrue(ssh.getBoolean("id4PathsObserved"))
            assertTrue(ssh.getBoolean("hostKeyMatched"))
            assertTrue(ssh.getBoolean("authenticated"))
            assertEquals("HARDWARE_UNPROVEN",ssh.getString("reason"))
            assertEquals(Probe.CANDIDATE,ssh.getString("firmware"))
            before.same(rig.disk.root)
            ui.tap(R.string.archive)
            ui.waitFor(R.string.add_carplay)
            assertNotNull(ui.find(R.string.required))
            ui.tap(R.string.plan_detail)
            val shown = ui.message().substringBefore("\n\n").lines()
            ui.close()
            val report = ModuleAudit(ui.app).embedded()
            assertEquals(report.plan(false).map { it.path },shown)
            assertEquals(9,shown.size)
            ui.tap(R.string.add_carplay)
            ui.tap(R.string.plan_detail)
            val combined = ui.message().substringBefore("\n\n").lines()
            ui.close()
            assertEquals(report.plan(true).map { it.path },combined)
            assertEquals(16,combined.size)
            before.same(rig.disk.root)
            controller.pause().stop().destroy()
            // The production path ends at NO-GO. Exercise the two exact lists on separate
            // isolated targets using only re-created inert bytes, never the APK payload.
            for (selection in listOf(shown,combined)) exerciseIsolatedPlan(selection)
            before.same(rig.disk.root)
        }
    }

    private fun exerciseIsolatedPlan(paths: List<String>) {
        val allowed = paths.toSet()
        assertEquals(paths.size,allowed.size)
        LoopbackRig(temporary.fresh(),allowed).use { server ->
            server.connectFiles()
            val all = RestoreProof.Snapshot(server.disk.root,true)
            assertThrows(IOException::class.java) { server.stage(false,true,false) }
            assertThrows(IOException::class.java) { server.stage(true,false,false) }
            all.same(server.disk.root)
            server.stage(true,true,false)
            val original = RestoreProof.Snapshot(server.disk.live,false)
            val install = DiskLab.Op.INSTALL
            assertThrows(IOException::class.java) {
                server.disk.apply(1,install,true,Long.MAX_VALUE) { step ->
                    if (step == DiskLab.Step.FIRST) {
                        server.interruptLink()
                        throw IOException("first directory disconnected")
                    }
                }
            }
            server.reconnect()
            assertEquals(DiskLab.Phase.REVERTED,server.disk.reconnect(true,DiskLab.NORMAL).phase())
            original.same(server.disk.live)
            val renameCount = server.moved
            val state = server.disk.apply(2,install,true,Long.MAX_VALUE,DiskLab.NORMAL)
            assertEquals(renameCount + 3*server.pkg.apps.size,server.moved)
            assertEquals(DiskLab.Phase.COMMITTED,state.phase())
            server.verifyViaSftp("/Plugins")
            val installed = RestoreProof.Snapshot(server.disk.live,false)
            val saved = server.disk.apply(3,DiskLab.Op.REMOVE,true,Long.MAX_VALUE,DiskLab.NORMAL)
            original.same(server.disk.live)
            installed.sameBackup(server.disk.backup(saved))
            server.verifyViaSftp("/"+saved.tx()+"/backup")
            server.reconnect()
            val restored = server.disk.apply(4,DiskLab.Op.RESTORE,true,Long.MAX_VALUE,DiskLab.NORMAL)
            assertEquals(restored,server.disk.apply(4,DiskLab.Op.RESTORE,true,Long.MAX_VALUE,DiskLab.NORMAL))
            server.verifyViaSftp("/Plugins")
            installed.same(server.disk.live)
            assertEquals(allowed,server.pkg.files.keys)
        }
    }

    @Test fun uiRejectsSuffixAndReportsPartialChecks() {
        wired()
        LoopbackRig(temporary.fresh()).use { rig ->
            TestEthernet.port = rig.port()
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            val ui = Screen(controller.get())
            val before = RestoreProof.Snapshot(rig.disk.root,true)
            rig.version("NBTevo_D15252I")
            val other = ui.ssh(rig)
            assertEquals("FIRMWARE_UNAPPROVED",other.getString("reason"))
            assertEquals("NBTevo_D15252I",other.getString("firmware"))
            ui.tap(R.string.home)
            rig.version("NBTevo_E15413A-test")
            val bad = ui.ssh(rig)
            assertTrue(bad.isNull("firmware"))
            assertEquals("UNKNOWN",bad.getString("type"))
            assertEquals("SSH_INCOMPLETE",bad.getString("reason"))
            ui.tap(R.string.home)
            rig.version(Probe.CANDIDATE)
            Files.delete(rig.omap.resolve("dev/i2c/i2c_1/acp"))
            val partial = ui.ssh(rig)
            assertEquals("SSH_INCOMPLETE",partial.getString("reason"))
            assertEquals(Probe.CANDIDATE,partial.getString("firmware"))
            assertTrue(partial.isNull("acp"))
            before.same(rig.disk.root)
            controller.pause().stop().destroy()
        }
    }
}
