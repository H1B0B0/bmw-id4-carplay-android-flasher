// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.modules.EvoId4Module
import org.id4.studio.modules.EvoId5Module
import org.id4.studio.modules.EvoId6Module
import org.id4.studio.modules.NbtClassicModule
import org.id4.studio.modules.ProjectionModule.Target
import org.junit.Assert.*
import org.junit.Test

class ModuleRegistryTest {
    @Test fun everyProfileUsesItsOwnModuleOrHasNoModule() {
        val implementations = mapOf(
            Target.NBT_CLASSIC to NbtClassicModule::class.java,
            Target.EVO_ID4 to EvoId4Module::class.java,
            Target.EVO_ID5 to EvoId5Module::class.java,
            Target.EVO_ID6 to EvoId6Module::class.java
        )
        assertEquals(Target.values().toSet(), implementations.keys)
        for ((target, implementation) in implementations) {
            val module = ModuleRegistry[target]
            assertEquals(target, module.target())
            assertEquals(implementation, module.javaClass)
        }

        val routes = mapOf(
            HeadProfile.NBT_CLASSIC to (ProfileCatalog.NBT to Target.NBT_CLASSIC),
            HeadProfile.EVO_ID4 to (ProfileCatalog.EARLY_EVO to Target.EVO_ID4),
            HeadProfile.EVO_ID5 to (ProfileCatalog.EVO_FIVE to Target.EVO_ID5),
            HeadProfile.EVO_ID6 to (ProfileCatalog.EVO_SIX to Target.EVO_ID6),
            HeadProfile.EVO_UNRESOLVED to (ProfileCatalog.EVO_ONLY to null),
            HeadProfile.UNKNOWN to (ProfileCatalog.MISSING to null),
            HeadProfile.CONFLICT to (ProfileCatalog.DISAGREEMENT to null),
            HeadProfile.INVALID to (ProfileCatalog.BAD_INPUT to null)
        )
        assertEquals(HeadProfile.values().toSet(), routes.keys)
        assertEquals(ProfileCatalog.values().toSet(), routes.values.map { it.first }.toSet())
        for ((profile, expected) in routes) {
            val (route, target) = expected
            val actual = ProfileCatalog.forProfile(profile)
            assertSame(profile.name, route, actual)
            assertSame(profile.name, target?.let { ModuleRegistry[it] }, actual.module)
        }
    }

    @Test fun classicAloneHasALocalZipAndId4UsesTheEmbeddedArchivePin() {
        val classic = checkNotNull(ModuleRegistry[Target.NBT_CLASSIC].archive())
        val id4 = checkNotNull(ModuleRegistry[Target.EVO_ID4].archive())
        assertEquals(Catalog.AACP.filename, id4.filename)
        assertEquals(Catalog.AACP.digest, id4.sha256)
        assertEquals(ModuleAudit.SIZE, id4.size)
        assertNotEquals(id4.sha256, classic.sha256)

        for (route in ProfileCatalog.values()) {
            assertSame(route.name, classic.takeIf { route == ProfileCatalog.NBT }, route.localArchive)
            val expectedInventory = Catalog.AACP.takeIf { route == ProfileCatalog.EARLY_EVO }
            assertSame(route.name, expectedInventory, route.inventory)
        }
    }

    @Test fun onlyId4AcceptsPreviewWithTheMatchingArchiveDigest() {
        val fixtureHash = "0".repeat(64)
        val androidAuto = ModuleAudit.Entry("NbtAad4/nbt-aad-id4", 1, fixtureHash)
        val carPlay = ModuleAudit.Entry("NbtCarPlay4/NbtCarPlay4.manifest", 1, fixtureHash)
        val excluded = ModuleAudit.Entry("NbtAad4/nbt-wifi", 1, fixtureHash)
        val report = ModuleAudit.Report(3, 3, Catalog.AACP.digest, listOf(androidAuto, carPlay, excluded))

        for (route in ProfileCatalog.values()) {
            if (route != ProfileCatalog.EARLY_EVO) {
                assertThrows(route.name, IllegalStateException::class.java) { route.preview(report, false) }
                assertThrows(route.name, IllegalStateException::class.java) { route.preview(report, true) }
            }
        }
        val id4 = ProfileCatalog.EARLY_EVO
        assertEquals(listOf(androidAuto), id4.preview(report, false))
        assertEquals(listOf(androidAuto, carPlay), id4.preview(report, true))
        assertThrows(IllegalStateException::class.java) { id4.preview(report.copy(sha = fixtureHash), true) }
    }
}
