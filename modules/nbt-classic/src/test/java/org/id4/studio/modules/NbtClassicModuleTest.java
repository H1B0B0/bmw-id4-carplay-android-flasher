// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.id4.studio.modules.ProjectionModule.Archive;
import org.id4.studio.modules.ProjectionModule.Support;
import org.id4.studio.modules.ProjectionModule.Target;
import org.junit.Test;

public final class NbtClassicModuleTest {
    private final ProjectionModule module = new NbtClassicModule();

    @Test
    public void declaresAuditedProjectionForOriginalNbt() {
        assertEquals(Target.NBT_CLASSIC, module.target());
        assertEquals(Support.LOCAL_AUDIT, module.androidAuto());
        assertEquals(Support.LOCAL_AUDIT, module.carPlay());
        assertEquals("valinet / nbt-aacp · PolyForm Noncommercial + GPLv3", module.credit());
    }

    @Test
    public void pinsExternalReleaseMetadata() {
        Archive archive = module.archive();

        assertEquals("https://github.com/valinet/nbt-aacp/releases/tag/v2026.12.25.154-0d6c4616",
                module.reference());
        assertNotNull(archive);
        assertEquals("NBT-AndroidAuto-Installer-2026.12.25.154-0d6c4616-python.zip", archive.filename);
        assertEquals(5_694_003L, archive.size);
        assertEquals("f8a397a5ad32abea1086c9c0bcce84035cc0093f1bfc6d5bfe4f18593c0bb464",
                archive.sha256);
    }
}
