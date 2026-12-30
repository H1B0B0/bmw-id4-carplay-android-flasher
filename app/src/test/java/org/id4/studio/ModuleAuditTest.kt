package org.id4.studio

import android.net.NetworkCapabilities
import android.net.NetworkCapabilities.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModuleAuditTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val dir get() = File(app.noBackupFilesDir, "projection")
    private val archive get() = File(dir,Catalog.AACP.filename)
    private fun fixture(): ByteArray {
        val zip = System.getProperty("id4.zip")
        org.junit.Assume.assumeNotNull(zip)
        return File(zip!!).readBytes()
    }

    @Test fun exactArchive() {
        val audit = ModuleAudit(app)
        assertThrows(IllegalStateException::class.java) { audit.prepare { it("bad".byteInputStream()) } }
        assertFalse(archive.exists())
        val data = fixture()
        val report = audit.prepare { it(data.inputStream()) }
        assertEquals(26,report.files)
        assertEquals(18,report.entries.size)
        assertTrue(report.pluginBytes > 0)
        val android = report.plan(false).map { it.path }
        assertEquals(9,android.size)
        assertTrue(android.all { it.startsWith("NbtAad4/") && !it.contains("carplay",true) })
        assertTrue("NbtAad4/nbt-aad-id4" in android)
        val combined = report.plan(true).map { it.path }
        assertTrue(combined.containsAll(android))
        assertEquals(16,combined.size)
        assertTrue("NbtAad4/nbt-carplay" in combined)
        assertTrue("NbtCarPlay4/NbtCarPlay4.manifest" in combined)
        assertFalse(combined.any { "wifi" in it })
        assertEquals(report,ModuleAudit(app).cached())
        assertArrayEquals(data,archive.readBytes())
        audit.forget()
        assertNull(audit.cached())
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun interruptedAndDamaged() {
        val data = fixture()
        val audit = ModuleAudit(app)
        val good = audit.prepare { it(data.inputStream()) }
        assertThrows(IOException::class.java) {
            audit.prepare { consume -> consume(data.inputStream()); throw IOException() }
        }
        for (invalid in listOf(data.copyOf(data.size-1),data + 0.toByte(),
                data.clone().apply { this[53] = (this[53].toInt() xor 2).toByte() })) {
            assertThrows(IllegalStateException::class.java) { audit.prepare { it(invalid.inputStream()) } }
            assertEquals(good,ModuleAudit(app).cached())
        }
        File(dir,"fetch-abrupt.part").writeText("incomplete")
        assertEquals(good,ModuleAudit(app).cached())
        assertEquals(listOf(archive),dir.listFiles()!!.toList())
        assertTrue(archive.delete())
        archive.writeText("cache corruption")
        assertThrows(IllegalStateException::class.java) { ModuleAudit(app).cached() }
        assertFalse(archive.exists())
    }

    @Test fun publisherAndRoute() {
        assertEquals("https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/download/v1.7.2-beta/NBT-Evo-ID4-1.7.2-beta-manual.zip", ModuleAudit.URL)
        val host = "release-assets.githubusercontent.com"
        assertEquals(host,Updates.redirect(ModuleAudit.URL,"https://$host/asset?source=test").host)
        for (bad in listOf("https://$host.example.com/", "http://$host/", "https://x@$host/",
                "https://$host:443/", "https://127.0.0.1/","https://$host/a#b"))
            assertThrows(IllegalStateException::class.java) { Updates.redirect(ModuleAudit.URL,bad) }
        fun route(vararg types: Int, valid: Boolean = true): NetworkCapabilities {
            val builder = NetworkCapabilities.Builder()
                .addCapability(NET_CAPABILITY_INTERNET).addCapability(NET_CAPABILITY_NOT_VPN)
            if (valid) builder.addCapability(NET_CAPABILITY_VALIDATED)
            types.forEach { builder.addTransportType(it) }
            return builder.build()
        }
        assertTrue(Updates.allowed(route(TRANSPORT_WIFI)))
        assertTrue(Updates.allowed(route(TRANSPORT_CELLULAR)))
        assertFalse(Updates.allowed(route(TRANSPORT_ETHERNET)))
        assertFalse(Updates.allowed(route(TRANSPORT_WIFI,TRANSPORT_ETHERNET)))
        assertFalse(Updates.allowed(route(TRANSPORT_WIFI,TRANSPORT_VPN)))
        assertFalse(Updates.allowed(route(TRANSPORT_WIFI,valid=false)))
    }
}
