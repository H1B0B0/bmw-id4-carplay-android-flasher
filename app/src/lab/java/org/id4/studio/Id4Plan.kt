// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.id4.studio.modules.Id4Readiness
import org.id4.studio.modules.Id4Readiness.Observation
import org.id4.studio.modules.Id4Readiness.PlannedFile
import org.id4.studio.modules.Id4Readiness.Presence.UNKNOWN
import org.id4.studio.modules.Id4Readiness.Reason
import org.id4.studio.modules.Id4Readiness.Slot

/** Project the audited archive into the offline preflight with no hardware observations. */
internal object Id4Plan {
    fun show(activity: ProfileActivity, report: ModuleAudit.Report, includeCarPlay: Boolean) {
        val files = report.plan(includeCarPlay)
        val observation = Observation(UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, null)
        val readiness = Id4Readiness.evaluate(observation, files.map { PlannedFile(it.size, Slot.UNKNOWN) },
            includeCarPlay)
        val selection = if (includeCarPlay) R.string.pair else R.string.aa_name
        val message = buildString {
            appendLine(activity.getString(R.string.id4_plan_selection, activity.getString(selection), files.size))
            val required = readiness.requiredBytes
            appendLine(if (required == null) activity.getString(R.string.id4_plan_space_unavailable)
                else activity.getString(R.string.id4_plan_space, required / 1024))
            appendLine()
            appendLine(activity.getString(R.string.id4_plan_incomplete))
            readiness.reasons.mapNotNull(::missingRequirement).forEach { item ->
                appendLine("• " + activity.getString(item))
            }
        }.trimEnd()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.id4_plan_open)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun missingRequirement(reason: Reason): Int? = when (reason) {
        Reason.EVO_UNKNOWN -> R.string.id4_plan_evo
        Reason.ID4_UNKNOWN -> R.string.id4_plan_interface
        Reason.DECODER_UNKNOWN -> R.string.id4_plan_decoder
        Reason.APPLE_CHIP_UNKNOWN -> R.string.id4_plan_apple
        Reason.BLUETOOTH_UNKNOWN -> R.string.id4_plan_bluetooth
        Reason.SLOT_UNKNOWN -> R.string.id4_plan_slots
        Reason.BACKUP_UNKNOWN -> R.string.id4_plan_backup
        Reason.FREE_SPACE_UNKNOWN -> R.string.id4_plan_free
        // An invalid or oversized plan already shows an unavailable size.
        else -> null
    }
}
