package org.id4.studio

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhoneLabTest {
    @Test fun actualZipAndRestart() {
        val context: Application = RuntimeEnvironment.getApplication()
        val lab = PhoneLab(context)
        assertThrows(IllegalStateException::class.java) { lab.prepare("bad".byteInputStream()) }
        assertFalse(lab.exists())
        val zip = System.getProperty("id4.zip")
        org.junit.Assume.assumeNotNull(zip)
        File(zip!!).inputStream().use { assertEquals(0, lab.prepare(it).active) }
        assertThrows(IllegalStateException::class.java) { lab.apply(PhoneLab.Action.INSTALL,false) }
        assertTrue(lab.apply(PhoneLab.Action.INTERRUPT,true).pending)
        val restarted = PhoneLab(context)
        assertTrue(restarted.blocked())
        assertThrows(IllegalStateException::class.java) { restarted.apply(PhoneLab.Action.INSTALL,true) }
        assertEquals(0,restarted.apply(PhoneLab.Action.RECOVER,true).active)
        assertFalse(restarted.blocked())
        assertEquals(3,restarted.apply(PhoneLab.Action.INSTALL,true).active)
        assertEquals(0,restarted.apply(PhoneLab.Action.REMOVE,true).active)
        assertEquals(3,PhoneLab(context).apply(PhoneLab.Action.RESTORE,true).active)
        File(context.noBackupFilesDir,"offline-lab/state").writeText("broken")
        assertTrue(restarted.blocked())
        assertThrows(IllegalStateException::class.java) { restarted.open() }
    }
}
