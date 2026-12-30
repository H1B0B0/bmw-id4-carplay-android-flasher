// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Context
import org.id4.studio.modules.ClassicLayout
import org.id4.studio.modules.Id5Layout
import org.id4.studio.modules.Id6Layout
import org.id4.studio.modules.PackageVault
import org.id4.studio.modules.PreparedFiles
import org.id4.studio.modules.ProjectionModule.Target
import java.io.File
import java.io.IOException

/** Materialize only known application components. No executable files are started here. */
internal object LocalPreparation {
    enum class Action { READ, PREPARE, REMOVE }
    data class State(
        val available: Boolean,
        val report: PreparedFiles.Report? = null,
        val inconsistent: Boolean = false
    )

    fun run(app: Context, route: ProfileCatalog, action: Action): State {
        val module = requireNotNull(route.module)
        val pin = requireNotNull(module.archive())
        val target = module.target()
        val root = app.noBackupFilesDir.canonicalFile
        val files = PreparedFiles(root, target)

        fun apply(archive: File, fromBackup: Boolean = false): State {
            val plan = when (target) {
                Target.NBT_CLASSIC -> ClassicLayout.select(archive).map {
                    PreparedFiles.Item(it, ClassicLayout.relative(it))
                }
                Target.EVO_ID4 -> archive.inputStream().use { input ->
                    Id4Layout.select(ModuleAudit(app).inspect(input)).map {
                        PreparedFiles.Item(it, Id4Layout.relative(it))
                    }
                }
                Target.EVO_ID5 -> Id5Layout.select(archive).map {
                    PreparedFiles.Item(it, Id5Layout.relative(it))
                }
                Target.EVO_ID6 -> Id6Layout.select(archive).map {
                    PreparedFiles.Item(it, Id6Layout.relative(it))
                }
            }
            when (action) {
                Action.READ -> Unit
                Action.PREPARE -> files.prepare(archive, pin, plan)
                Action.REMOVE -> files.discard(plan)
            }
            // Never use the initial write result for the status shown to the user.
            return try {
                val report = files.inspect(pin, plan)
                // The screen can offer preparation only when the active ZIP is available.
                State(!fromBackup || report != null, report)
            } catch (_: IOException) {
                State(true, inconsistent = true)
            }
        }

        if (target != Target.EVO_ID4) {
            val vault = PackageVault(root, target)
            return vault.readVerifiedCopy(pin, action != Action.PREPARE) { archive, fromBackup ->
                apply(archive, fromBackup)
            } ?: State(false)
        }
        val archive = File.createTempFile("id4-source-", ".bin", app.cacheDir)
        try {
            app.assets.open(pin.filename).use { input ->
                archive.outputStream().use { output -> check(input.copyTo(output) == pin.size) }
            }
            return apply(archive)
        } finally {
            check(archive.delete() || !archive.exists())
        }
    }
}
