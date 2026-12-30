// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.modules.*
import org.id4.studio.modules.ProjectionModule.Target

/** Only the Lab application wires the four independent libraries together. */
internal object ModuleRegistry {
    private val byTarget = listOf(NbtClassicModule(), EvoId4Module(), EvoId5Module(), EvoId6Module())
        .associateBy { it.target() }
        .also { check(it.keys == Target.values().toSet()) }

    operator fun get(target: Target): ProjectionModule = byTarget.getValue(target)
}
