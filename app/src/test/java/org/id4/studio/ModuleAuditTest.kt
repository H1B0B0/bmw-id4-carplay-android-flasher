package org.id4.studio

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModuleAuditTest {
    @Test fun exactArchive() {
        val app = RuntimeEnvironment.getApplication()
        val audit = ModuleAudit(app)
        assertThrows(IllegalStateException::class.java) { audit.inspect("bad".byteInputStream()) }
        val zip = System.getProperty("id4.zip")
        org.junit.Assume.assumeNotNull(zip)
        val data = File(zip!!).readBytes()
        val report = audit.inspect(data.inputStream())
        assertEquals(26,report.files)
        assertTrue(report.pluginBytes > 0)
        data[53] = (data[53].toInt() xor 2).toByte()
        assertThrows(IllegalStateException::class.java) { audit.inspect(data.inputStream()) }
        assertFalse(app.cacheDir.listFiles()!!.any { it.name.startsWith("id4-audit-") })
    }
}
