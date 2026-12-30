// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogDiskLabTest {
    @get:Rule val temporary = LabFolders()

    @Test fun displayedPlansSelectOnlyTheirInertFixtureFiles() {
        val (androidAuto, combined) = selectedPayloads()
        assertTrue(combined.files.keys.containsAll(androidAuto.files.keys))
        assertNotEquals(androidAuto.identity, combined.identity)
    }

    @Test fun displayedPlansDriveDiskLabBackupAndRecovery() {
        val sandbox = temporary.fresh()
        for (payload in selectedPayloads()) {
            val lab = DiskLab.create(sandbox, payload)
            val empty = RestoreProof.Snapshot(lab.live, false)
            val installed = lab.apply(1, DiskLab.Op.INSTALL, true, Long.MAX_VALUE, DiskLab.NORMAL)
            assertEquals(DiskLab.Phase.COMMITTED, installed.phase())
            empty.sameBackup(backupPath(lab, installed))
            verifyInstalledFiles(lab.live, payload)

            FixtureText.write(lab.live.resolve("unrelated"), "keep this unrelated fixture")
            val before = RestoreProof.Snapshot(lab.live, false)
            val store = Files.createTempDirectory(sandbox, "id4-vault-")
            val second = RecoveryVault(store, lab.root, lab.unit(), payload)
            val interrupted = IOException("Interrupted after moving the first plugin")
            val failure = assertThrows(IOException::class.java) {
                lab.apply(2, DiskLab.Op.REMOVE, true, Long.MAX_VALUE) { step ->
                    if (step == DiskLab.Step.PREPARED)
                        second.checkpoint(true, Long.MAX_VALUE, RecoveryVault.OK)
                    if (step == DiskLab.Step.FIRST) throw interrupted
                }
            }
            assertSame(interrupted, failure)
            assertTrue(Files.notExists(lab.live.resolve("NbtAad4")))

            val reopened = DiskLab(lab.root, payload, lab.unit())
            val pending = reopened.read()
            assertEquals(DiskLab.Phase.PENDING, pending.phase())
            val backup = backupPath(reopened, pending)
            before.sameBackup(backup)
            val copy = second.published(pending).resolve("backup")
            before.sameBackup(copy)
            val protectedCopy = RestoreProof.Snapshot(store, true)
            Files.move(backup, sandbox.resolve("unavailable-" + pending.tx()))
            assertThrows(IOException::class.java) { reopened.reconnect(true, DiskLab.NORMAL) }
            assertEquals(pending, reopened.read())
            RecoveryVault(store, reopened.root, reopened.unit(), payload)
                .repair(pending, true, Long.MAX_VALUE, RecoveryVault.OK)
            before.sameBackup(backup)
            val saved = RestoreProof.Snapshot(backup, true)

            val restored = reopened.reconnect(true, DiskLab.NORMAL)
            assertEquals(DiskLab.Phase.REVERTED, restored.phase())
            assertEquals(pending.tx(), restored.tx())
            before.same(reopened.live)
            saved.same(backup)
            val recovered = RestoreProof.Snapshot(reopened.root, true)
            assertEquals(restored, DiskLab(lab.root, payload, lab.unit()).reconnect(true, DiskLab.NORMAL))
            recovered.same(reopened.root)
            protectedCopy.same(store)
        }
    }

    private fun selectedPayloads(): List<Payload> {
        val original = Payload("-", Path.of(System.getProperty("id4.inventory")))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val screen = controller.get()
            fun find(id: Int) = texts(screen.window.decorView)
                .firstOrNull { it.text.toString() == screen.getString(id) }
            fun tap(id: Int) = requireNotNull(find(id)) { screen.getString(id) }.performClick()
            fun displayedPayload(expectedFiles: Int): Payload {
                assertTrue(tap(R.string.plan_detail))
                val dialog = ShadowDialog.getLatestDialog() as AlertDialog
                assertTrue(dialog.isShowing)
                val message = requireNotNull(dialog.findViewById<TextView>(android.R.id.message))
                    .text.toString()
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
                shadowOf(Looper.getMainLooper()).idle()
                val sections = message.split("\n\nSHA-256 · ZIP\n")
                assertEquals(2, sections.size)
                assertEquals(Catalog.AACP.digest, sections[1])
                val paths = sections[0].lines()
                assertEquals(expectedFiles, paths.size)
                val payload = original.selection(paths.toSet())
                assertEquals(paths.size, payload.files.size)
                assertEquals(paths.toSet(), payload.files.keys)
                payload.files.forEach { (name, bytes) ->
                    assertArrayEquals(name, inertBytes(name), bytes)
                }
                return payload
            }

            assertTrue(tap(R.string.archive))
            val deadline = System.nanoTime() + 10_000_000_000L
            while (find(R.string.add_carplay) == null && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            assertNotNull(find(R.string.add_carplay))
            val androidAuto = displayedPayload(9)
            val carplay = find(R.string.add_carplay) as android.widget.CompoundButton
            assertFalse(carplay.isChecked)
            carplay.performClick()
            assertTrue(carplay.isChecked)
            val combined = displayedPayload(16)
            return listOf(androidAuto, combined)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun texts(view: View): Sequence<TextView> = when (view) {
        is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
        is TextView -> sequenceOf(view)
        else -> emptySequence()
    }

    // Read the copy directly, without DiskLab's backup or verification methods.
    private fun backupPath(lab: DiskLab, state: DiskLab.State) =
        lab.root.resolve(state.tx().toString()).resolve("backup")

    private fun verifyInstalledFiles(root: Path, payload: Payload) {
        val expected = payload.files.keys + payload.apps
        val paths = Files.walk(root).use { tree ->
            tree.skip(1).map { root.relativize(it).toString() }.toList().toSet()
        }
        assertEquals(expected, paths)
        for (folder in payload.apps) assertTrue(Files.isDirectory(root.resolve(folder)))
        for (path in payload.files.keys) {
            assertArrayEquals(path, inertBytes(path), Files.readAllBytes(root.resolve(path)))
        }
    }

    private fun inertBytes(path: String) = "inert test data $path".toByteArray(Charsets.UTF_8)
}
