package org.id4.studio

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
    private val dir get() = File(app.cacheDir, "audit")

    @Test fun exactArchive() {
        val report = ModuleAudit(app).embedded()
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
        assertEquals(report,ModuleAudit(app).embedded())
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun interruptedAndDamaged() {
        val data = app.assets.open(Catalog.AACP.filename).use { it.readBytes() }
        val audit = ModuleAudit(app)
        assertThrows(IOException::class.java) {
            audit.inspect(object : java.io.InputStream() {
                override fun read(): Int = throw IOException()
            })
        }
        for (invalid in listOf(data.copyOf(data.size-1),data + 0.toByte(),
                data.clone().apply { this[53] = (this[53].toInt() xor 2).toByte() })) {
            assertThrows(IllegalStateException::class.java) { audit.inspect(invalid.inputStream()) }
            assertTrue(dir.listFiles()!!.isEmpty())
        }
        File(dir,"verify-abrupt.part").writeText("incomplete")
        assertEquals(26,audit.embedded().files)
        assertTrue(dir.listFiles()!!.isEmpty())
    }
}
