// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.id4.studio.modules.ClassicInventory
import org.id4.studio.modules.ClassicManifest
import org.id4.studio.modules.ClassicContent
import org.id4.studio.modules.ComponentTrial
import org.id4.studio.modules.Id5Content
import org.id4.studio.modules.Id6Content
import org.id4.studio.modules.Id5Inventory
import org.id4.studio.modules.Id6Inventory
import org.id4.studio.modules.PackageVault
import org.id4.studio.modules.ProjectionModule
import org.id4.studio.modules.ProjectionModule.Target
import java.io.DataInputStream
import java.io.File
import java.io.InputStream

/** Package storage is private to this app. No target paths, installers or vehicle transports. */
internal abstract class StudioPackages : StudioDiagnostics() {
    protected abstract val currentRoute: ProfileCatalog?
    protected abstract fun <T> readLocal(read: () -> T, done: (T?) -> Unit)
    private val openDocument = java.util.concurrent.atomic.AtomicReference<LocalDocument?>()

    protected fun <T> readDocument(uri: Uri, use: (InputStream) -> T): T {
        val document = LocalDocument(contentResolver, uri)
        check(openDocument.compareAndSet(null, document))
        try {
            runOnUiThread {
                if (isDestroyed || isFinishing) document.cancel()
                else if (openDocument.get() === document) {
                    val cancel = button(android.R.string.cancel) {}
                    cancel.setOnClickListener {
                        document.cancel()
                        cancel.isEnabled = false
                    }
                    cancel.tag = document
                }
            }
            return document.read(use).also { check(!document.cancelled) }
        } finally {
            openDocument.compareAndSet(document, null)
            runOnUiThread {
                val cancel = body.findViewWithTag<android.view.View>(document)
                if (cancel != null) body.removeView(cancel)
            }
        }
    }

    override fun onDestroy() {
        openDocument.get()?.cancel()
        super.onDestroy()
    }
    private var picking: ProfileCatalog? = null
    private val packagePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { reply ->
        val route = picking
        picking = null
        if (route == null || route != currentRoute || reply.resultCode != RESULT_OK) return@registerForActivityResult
        val uri = reply.data?.data
        showVault(route) { vault, pin ->
            require(uri?.scheme == "content")
            // Only commit after the bounded provider read has completed successfully.
            require(pin.size in 1..6_000_000L)
            val bytes = readDocument(requireNotNull(uri)) { stream ->
                ByteArray(pin.size.toInt()).also {
                    DataInputStream(stream).readFully(it)
                    require(stream.read() == -1)
                }
            }
            bytes.inputStream().use { vault.store(pin, it) }
        }
    }

    private data class Snapshot(
        val available: Boolean, val backup: Boolean, val failure: Boolean,
        val inventoryFailed: Boolean = false,
        val classic: ClassicInventory.Report? = null, val manifest: ClassicManifest.Report? = null,
        val evo: ModuleAudit.Report? = null, val projectFiles: Int? = null
    )

    protected fun showVault(
        route: ProfileCatalog,
        change: ((PackageVault, ProjectionModule.Archive) -> Unit)? = null
    ) {
        if (busy || route != currentRoute) return
        val module = requireNotNull(route.module)
        val pin = requireNotNull(module.archive())
        val target = module.target()
        val app = applicationContext
        start()
        label(route.title, 24f)
        label(R.string.vault_scope, 15f)
        status()
        result.setText(R.string.waiting)
        readLocal({
            val vault = PackageVault(app.noBackupFilesDir.canonicalFile, target)
            val failed = try {
                change?.invoke(vault, pin)
                false
            } catch (_: Exception) { true }
            val ready = vault.contains(pin)
            val backup = vault.hasBackup(pin)
            val snapshot = Snapshot(ready, backup, failed)
            if (!ready) return@readLocal snapshot
            try {
                val file = vault.verifiedFile(pin)
                when (target) {
                    Target.NBT_CLASSIC -> snapshot.copy(
                        classic = ClassicInventory.inspect(file), manifest = ClassicManifest.inspect(file))
                    Target.EVO_ID4 -> snapshot.copy(
                        evo = file.inputStream().use { ModuleAudit(app).inspect(it) })
                    Target.EVO_ID5 -> snapshot.copy(projectFiles = Id5Inventory.inspect(file))
                    Target.EVO_ID6 -> snapshot.copy(projectFiles = Id6Inventory.inspect(file))
                }
            } catch (_: Exception) {
                // A failed secondary inventory must not hide verified backups or recovery actions.
                snapshot.copy(inventoryFailed = true)
            }
        }) { state ->
            if (route != currentRoute) return@readLocal
            result.setText(when {
                state == null -> R.string.vault_error
                state.available -> R.string.vault_ready
                else -> R.string.vault_empty
            })
            if (state?.failure == true) label(R.string.vault_error)
            if (state?.inventoryFailed == true) label(R.string.vault_inventory_error)
            if (state?.backup == true) label(R.string.vault_backed)
            state?.classic?.let { info ->
                label(R.string.vault_inventory, 15f).text = getString(
                    R.string.vault_inventory, info.files, info.payloadFiles, info.payloadBytes)
                if (info.androidAuto && info.carPlay) label(R.string.vault_components, 15f)
            }
            state?.evo?.let { info ->
                label(R.string.vault_evo, 15f).text = getString(
                    R.string.vault_evo, info.files, info.plan(false).size, info.plan(true).size)
            }
            state?.manifest?.let { report ->
                label(R.string.vault_manifest, 15f).text = getString(
                    R.string.vault_manifest, report.verifiedFiles, report.verifiedBytes)
                button(R.string.trial_run) {
                    start()
                    label(route.title, 24f)
                    status()
                    result.setText(R.string.trial_busy)
                    readLocal({
                        val file = PackageVault(app.noBackupFilesDir.canonicalFile, target).verifiedFile(pin)
                        ClassicTrial.run(app.cacheDir, file, pin)
                    }) { ok ->
                        result.setText(if (ok == true) R.string.trial_pass else R.string.trial_fail)
                        button(R.string.vault_open) { showVault(route) }
                    }
                }
            }
            state?.projectFiles?.let { count ->
                val id = if (target == Target.EVO_ID5) R.string.vault_id5 else R.string.vault_id6
                label(id, 15f).text = getString(id, count)
            }
            if (state?.available == true && !state.inventoryFailed) {
                componentTrial(route, embedded = null) { true }
            }
            if (state != null) {
                if (state.available && !state.backup) {
                    button(R.string.vault_backup) { showVault(route) { vault, copy -> vault.backup(copy) } }
                }
                if (!state.available && state.backup) {
                    button(R.string.vault_restore) { showVault(route) { vault, copy -> vault.restore(copy) } }
                }
                if (state.available && state.backup) {
                    button(R.string.vault_remove) {
                        confirm(R.string.vault_remove_help) {
                            showVault(route) { vault, copy ->
                                check(vault.hasBackup(copy))
                                vault.removeLocalCopy()
                            }
                        }
                    }
                }
                when (target) {
                    Target.EVO_ID4 -> if (!state.available) {
                        button(R.string.vault_embed) {
                            showVault(route) { vault, copy ->
                                app.assets.open(copy.filename).use { vault.store(copy, it) }
                            }
                        }
                    }
                    Target.NBT_CLASSIC -> if (!state.available) {
                        button(R.string.vault_download) {
                            confirm(R.string.vault_network) {
                                showVault(route) { vault, copy ->
                                    PackageDownload.fetch(app, module) { input -> vault.store(copy, input) }
                                }
                            }
                        }
                    }
                    else -> label(if (target == Target.EVO_ID5) R.string.modules_id5 else R.string.modules_id6, 15f)
                }
                if (target != Target.EVO_ID4) button(R.string.vault_import) {
                    picking = route
                    try {
                        packagePicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "application/zip"
                            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                        })
                    } catch (_: Exception) {
                        picking = null
                        label(R.string.vault_error)
                    }
                }
            }
            group {
                label(R.string.module_source, 19f)
                label(R.string.module_source, 14f).text =
                    listOf(module.credit(), pin.filename, pin.sha256, module.reference()).joinToString("\n\n")
            }
            button(R.string.profile_result) { modules() }
        }
    }

    /** Returns an invalidator so a selection change cannot leave a previous result visible. */
    protected fun componentTrial(
        route: ProfileCatalog, embedded: ModuleAudit.Report?, carPlay: () -> Boolean
    ): () -> Unit {
        val module = requireNotNull(route.module)
        val pin = requireNotNull(module.archive())
        val target = module.target()
        val app = applicationContext
        val help = when (target) {
            Target.NBT_CLASSIC -> R.string.component_classic
            Target.EVO_ID4 -> if (embedded == null) R.string.component_combined else R.string.component_id4
            Target.EVO_ID5 -> R.string.component_id5
            Target.EVO_ID6 -> R.string.component_id6
        }
        val note = label(help, 14f)
        note.accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        var revision = 0
        button(R.string.component_trial) {
            val selected = carPlay()
            val request = ++revision
            note.setText(R.string.component_busy)
            readLocal({
                val cache = app.cacheDir
                if (embedded != null) {
                    check(target == Target.EVO_ID4)
                    val trialZip = File.createTempFile("id4-copy-", ".bin", cache)
                    try {
                        app.assets.open(pin.filename).use { input ->
                            trialZip.outputStream().use { output -> check(input.copyTo(output) == pin.size) }
                        }
                        ComponentTrial.run(cache, trialZip, pin, Id4Content.select(embedded, selected))
                    } finally {
                        check(trialZip.delete() || !trialZip.exists())
                    }
                } else {
                    val vault = PackageVault(app.noBackupFilesDir.canonicalFile, target)
                    val archive = vault.verifiedFile(pin)
                    val entries = when (target) {
                        Target.NBT_CLASSIC -> ClassicContent.select(archive)
                        Target.EVO_ID4 -> archive.inputStream().use {
                            Id4Content.select(ModuleAudit(app).inspect(it), selected)
                        }
                        Target.EVO_ID5 -> Id5Content.select(archive)
                        Target.EVO_ID6 -> Id6Content.select(archive)
                    }
                    ComponentTrial.run(cache, archive, pin, entries)
                }
            }) { report ->
                if (request != revision || route != currentRoute) return@readLocal
                note.text = if (report == null) getString(R.string.component_error) else getString(
                    R.string.component_pass, report.files, report.bytes, report.nativeFiles,
                    if (report.machine == 3) "x86" else "ARM", report.sha256
                )
            }
        }
        return { revision++ ; note.setText(help) }
    }

    private fun confirm(message: Int, action: () -> Unit) {
        MaterialAlertDialogBuilder(this).setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (!isFinishing && !isDestroyed && !busy) action()
            }.show()
    }
}
