// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.id4.studio.modules.ClassicInventory
import org.id4.studio.modules.PackageVault
import org.id4.studio.modules.ProjectionModule
import org.id4.studio.modules.ProjectionModule.Target

/** Package storage is private to this app. No target paths, installers or vehicle transports. */
internal abstract class StudioPackages : StudioDiagnostics() {
    protected abstract val currentRoute: ProfileCatalog?
    protected abstract fun <T> readLocal(read: () -> T, done: (T?) -> Unit)
    private var picking: ProfileCatalog? = null
    private val packagePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { reply ->
        val route = picking
        picking = null
        if (route == null || route != currentRoute || reply.resultCode != RESULT_OK) return@registerForActivityResult
        val uri = reply.data?.data
        showVault(route) { vault, pin ->
            require(uri?.scheme == "content")
            requireNotNull(contentResolver.openInputStream(requireNotNull(uri))).use { vault.store(pin, it) }
        }
    }

    private data class Snapshot(
        val available: Boolean, val backup: Boolean, val failure: Boolean,
        val classic: ClassicInventory.Report?, val evo: ModuleAudit.Report?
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
            val file = if (ready) vault.verifiedFile(pin) else null
            val classic = if (file != null && target == Target.NBT_CLASSIC) ClassicInventory.inspect(file) else null
            val evo = if (file != null && target == Target.EVO_ID4)
                file.inputStream().use { ModuleAudit(app).inspect(it) } else null
            Snapshot(ready, backup, failed, classic, evo)
        }) { state ->
            if (route != currentRoute) return@readLocal
            result.setText(when {
                state == null -> R.string.vault_error
                state.available -> R.string.vault_ready
                else -> R.string.vault_empty
            })
            if (state?.failure == true) label(R.string.vault_error)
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

    private fun confirm(message: Int, action: () -> Unit) {
        MaterialAlertDialogBuilder(this).setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (!isFinishing && !isDestroyed && !busy) action()
            }.show()
    }
}
