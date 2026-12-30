// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import java.io.File
import org.id4.studio.modules.PackageVault
import org.id4.studio.modules.ProjectionModule.Target
import org.id4.studio.LocalPreparation.Action
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalPreparationTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val root get() = app.noBackupFilesDir.canonicalFile

    @Test fun missingArchiveAndUnresolvedProfileProduceNoFiles() {
        for (route in listOf(ProfileCatalog.NBT, ProfileCatalog.EVO_FIVE, ProfileCatalog.EVO_SIX)) {
            assertFalse(LocalPreparation.run(app, route, Action.PREPARE).available)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LocalPreparation.run(app, ProfileCatalog.EVO_ONLY, Action.PREPARE)
        }
        assertFalse(root.listFiles().orEmpty().any { it.name.startsWith("prepared-") })
    }

    @Test fun embeddedId4ExcludesOwnershipMarkersAndDetectsDamageWithoutTrustingTheReceipt() {
        val route = ProfileCatalog.EARLY_EVO
        val report = requireNotNull(LocalPreparation.run(app, route, Action.PREPARE).report)
        assertEquals(13, report.files)
        assertEquals(3_186_309L, report.bytes)
        val current = root.resolve("prepared-EVO_ID4/current")
        assertTrue(Id4Layout.installerMetadata.none { current.resolve(it).exists() })
        assertEquals(report.sha256, LocalPreparation.run(app, route, Action.READ).report?.sha256)
        val manifest = current.resolve("Plugins/NbtCarPlay4/NbtCarPlay4.manifest")
        val changed = manifest.readBytes()
        changed[0] = (changed[0].toInt() xor 1).toByte()
        manifest.writeBytes(changed)
        assertTrue(LocalPreparation.run(app, route, Action.READ).inconsistent)
        assertNull(LocalPreparation.run(app, route, Action.REMOVE).report)
        assertFalse(current.exists())
        assertEquals(26, ModuleAudit(app).embedded().files)
    }

    @Test fun verifiedBackupLetsTheUserInspectAndRemoveTheExistingClassicSelection() {
        val source = System.getenv("NBT_CLASSIC_ZIP")
        assumeTrue(!source.isNullOrBlank())
        val route = ProfileCatalog.NBT
        val pin = requireNotNull(route.localArchive)
        val vault = PackageVault(root, Target.NBT_CLASSIC)
        File(requireNotNull(source)).inputStream().use { vault.store(pin, it) }
        vault.backup(pin)
        val report = requireNotNull(LocalPreparation.run(app, route, Action.PREPARE).report)
        assertEquals(15, report.files)
        assertEquals(9_570_613L, report.bytes)
        val current = root.resolve("prepared-NBT_CLASSIC/current")
        vault.removeLocalCopy()
        val read = LocalPreparation.run(app, route, Action.READ)
        assertTrue(read.available)
        assertEquals(report.sha256, read.report?.sha256)
        assertFalse(LocalPreparation.run(app, route, Action.PREPARE).available)
        assertTrue(current.isDirectory)

        val removed = LocalPreparation.run(app, route, Action.REMOVE)
        assertFalse(removed.available)
        assertNull(removed.report)
        assertFalse(current.exists())
        assertFalse(LocalPreparation.run(app, route, Action.READ).available)
        assertFalse(LocalPreparation.run(app, route, Action.PREPARE).available)
        assertFalse(LocalPreparation.run(app, route, Action.REMOVE).available)
        assertFalse(vault.contains(pin))
        assertTrue(vault.hasBackup(pin))
    }
}
