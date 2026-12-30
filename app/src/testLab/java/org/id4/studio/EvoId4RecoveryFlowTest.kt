// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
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
class EvoId4RecoveryFlowTest {
    @get:Rule val temporary = LabFolders()

    @Test fun launcherPlansRestoreOriginalFixtureAfterInterruptedRemoval() {
        val (androidAuto, combined) = displayedPlans()
        assertTrue(combined.containsAll(androidAuto))
        assertTrue("NbtCarPlay4/NbtCarPlay4.manifest" in combined)
        val fixtures = Payload("-", Path.of(System.getProperty("id4.inventory")))
        for (paths in listOf(androidAuto, combined)) {
            val payload = fixtures.selection(paths)
            checkRecovery(paths, payload)
        }
    }

    private fun checkRecovery(paths: Set<String>, payload: Payload) {
        val sandbox = temporary.fresh()
        val lab = DiskLab.create(sandbox, payload)
        FixtureText.write(lab.live.resolve("unrelated"), "keep original fixture data")
        val empty = RestoreProof.Snapshot(lab.live, false)
        val installed = lab.apply(1, DiskLab.Op.INSTALL, true, Long.MAX_VALUE, DiskLab.NORMAL)
        assertEquals(DiskLab.Phase.COMMITTED, installed.phase())
        empty.sameBackup(backupAt(lab, installed))
        val files = Files.walk(lab.live).use { tree ->
            tree.filter { Files.isRegularFile(it) }.map { lab.live.relativize(it).toString() }.toList().toSet()
        }
        assertEquals(paths + "unrelated", files)
        for (path in paths) {
            assertEquals(path, "inert test data $path", FixtureText.read(lab.live.resolve(path)))
        }

        val original = RestoreProof.Snapshot(lab.live, false)
        val store = Files.createTempDirectory(sandbox, "id4-vault-")
        val vault = RecoveryVault(store, lab.root, lab.unit(), payload)
        val interruption = IOException("Interrupted after moving the first plugin")
        assertSame(interruption, assertThrows(IOException::class.java) {
            lab.apply(2, DiskLab.Op.REMOVE, true, Long.MAX_VALUE) { step ->
                if (step == DiskLab.Step.PREPARED) vault.checkpoint(true, Long.MAX_VALUE, RecoveryVault.OK)
                if (step == DiskLab.Step.FIRST) throw interruption
            }
        })
        assertTrue(Files.notExists(lab.live.resolve("NbtAad4")))

        val reopened = DiskLab(lab.root, payload, lab.unit())
        val pending = reopened.read()
        assertEquals(DiskLab.Phase.PENDING, pending.phase())
        val backup = backupAt(reopened, pending)
        original.sameBackup(backup)
        original.sameBackup(vault.published(pending).resolve("backup"))
        val savedVault = RestoreProof.Snapshot(store, true)
        Files.move(backup, sandbox.resolve("unavailable-backup"))
        assertThrows(IOException::class.java) { reopened.reconnect(true, DiskLab.NORMAL) }
        assertEquals(pending, reopened.read())

        RecoveryVault(store, reopened.root, reopened.unit(), payload)
            .repair(pending, true, Long.MAX_VALUE, RecoveryVault.OK)
        original.sameBackup(backup)
        val restored = reopened.reconnect(true, DiskLab.NORMAL)
        assertEquals(DiskLab.Phase.REVERTED, restored.phase())
        assertEquals(pending.tx(), restored.tx())
        original.same(reopened.live)
        original.sameBackup(backup)
        savedVault.same(store)
    }

    private fun backupAt(lab: DiskLab, state: DiskLab.State) =
        lab.root.resolve(state.tx().toString()).resolve("backup")

    private fun displayedPlans(): Pair<Set<String>, Set<String>> {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val screen = controller.get()
            fun find(id: Int) = texts(screen.window.decorView)
                .firstOrNull { it.isClickable && it.text.toString() == screen.getString(id) }
            fun tap(id: Int) = requireNotNull(find(id)) { screen.getString(id) }.performClick()
            fun displayedPaths(count: Int): Set<String> {
                assertTrue(tap(R.string.plan_detail))
                val dialog = ShadowDialog.getLatestDialog() as AlertDialog
                assertTrue(dialog.isShowing)
                val message = requireNotNull(dialog.findViewById<TextView>(android.R.id.message)).text
                val sections = message.toString().split("\n\nSHA-256 · ZIP\n")
                assertEquals(2, sections.size)
                assertEquals(Catalog.AACP.digest, sections[1])
                val lines = sections[0].lines()
                assertEquals(count, lines.size)
                assertEquals(count, lines.toSet().size)
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
                shadowOf(Looper.getMainLooper()).idle()
                return lines.toSet()
            }

            assertTrue(tap(R.string.enter_version))
            texts(screen.window.decorView).filterIsInstance<EditText>().single().setText("NBTevo_A12345Z")
            tap(R.string.hmi_4)
            assertTrue((find(R.string.hmi_4) as CompoundButton).isChecked)
            assertTrue(tap(R.string.review_profile))
            assertTrue(tap(R.string.review_inventory))
            val deadline = System.nanoTime() + 10_000_000_000L
            while (find(R.string.plan_detail) == null && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            val toggle = find(R.string.add_carplay) as CompoundButton
            assertFalse(toggle.isChecked)
            val androidAuto = displayedPaths(9)
            toggle.performClick()
            assertTrue(toggle.isChecked)
            return androidAuto to displayedPaths(16)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun texts(view: View): Sequence<TextView> = when (view) {
        is ViewGroup -> (0 until view.childCount).asSequence().flatMap { texts(view.getChildAt(it)) }
        is TextView -> sequenceOf(view)
        else -> emptySequence()
    }
}
