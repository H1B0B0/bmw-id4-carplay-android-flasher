// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.modules.ProjectionModule
import org.id4.studio.modules.ProjectionModule.Target

/** Lab-only presentation policy. A choice is never a hardware verification or a write permit. */
internal enum class ProfileCatalog(
    val title: Int, val detail: Int, private val target: Target? = null
) {
    NBT(R.string.profile_classic, R.string.modules_classic, Target.NBT_CLASSIC),
    EARLY_EVO(R.string.profile_id4, R.string.modules_id4, Target.EVO_ID4),
    EVO_FIVE(R.string.profile_id5, R.string.modules_id5, Target.EVO_ID5),
    EVO_SIX(R.string.profile_id6, R.string.modules_id6, Target.EVO_ID6),
    EVO_ONLY(R.string.profile_evo_only, R.string.modules_evo_only),
    MISSING(R.string.profile_missing, R.string.modules_missing),
    DISAGREEMENT(R.string.profile_conflict, R.string.modules_conflict),
    BAD_INPUT(R.string.profile_invalid, R.string.modules_invalid);

    val module: ProjectionModule? get() = target?.let { ModuleRegistry[it] }
    val localArchive: ProjectionModule.Archive? get() =
        if (target == Target.NBT_CLASSIC) module?.archive() else null

    val inventory: Catalog? get() {
        if (target != Target.EVO_ID4) return null
        val pin = module?.archive() ?: return null
        return Catalog.AACP.takeIf {
            it.digest == pin.sha256 && it.filename == pin.filename && pin.size == ModuleAudit.SIZE
        }
    }

    fun preview(report: ModuleAudit.Report, carPlay: Boolean): List<ModuleAudit.Entry> {
        val archive = checkNotNull(inventory)
        check(archive.digest == report.sha)
        return report.plan(carPlay)
    }

    companion object {
        fun forProfile(profile: HeadProfile): ProfileCatalog = when (profile) {
            HeadProfile.NBT_CLASSIC -> NBT
            HeadProfile.EVO_ID4 -> EARLY_EVO
            HeadProfile.EVO_ID5 -> EVO_FIVE
            HeadProfile.EVO_ID6 -> EVO_SIX
            HeadProfile.EVO_UNRESOLVED -> EVO_ONLY
            HeadProfile.UNKNOWN -> MISSING
            HeadProfile.CONFLICT -> DISAGREEMENT
            HeadProfile.INVALID -> BAD_INPUT
        }
    }
}
