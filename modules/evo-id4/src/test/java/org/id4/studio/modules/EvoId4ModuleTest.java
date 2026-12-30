// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.id4.studio.modules.ProjectionModule.Archive;
import org.id4.studio.modules.ProjectionModule.Support;
import org.id4.studio.modules.ProjectionModule.Target;
import org.junit.Test;

public final class EvoId4ModuleTest {
    private final ProjectionModule module = new EvoId4Module();

    @Test
    public void declaresTheEmbeddedPreviewForBothProjections() {
        assertEquals(Target.EVO_ID4, module.target());
        assertEquals(Support.EMBEDDED_PREVIEW, module.androidAuto());
        assertEquals(Support.EMBEDDED_PREVIEW, module.carPlay());
        assertEquals("Kordoff / Cars Done · PolyForm Noncommercial + GPLv3", module.credit());
    }

    @Test
    public void pinsSourceAndManualArchiveMetadata() {
        assertEquals("https://github.com/cars-done/NBT-EVO-ID4-AACP/tree/"
                + "55ecde617c2fc496a0893a643c98ee1f75e1bea6", module.reference());
        Archive archive = module.archive();
        assertNotNull(archive);
        assertEquals("NBT-Evo-ID4-1.7.2-beta-manual.zip", archive.filename);
        assertEquals(3_171_886L, archive.size);
        assertEquals("48e5e56c31e22937bc0c421a8cbdf399b0e7732d78e187a47f5b5f64e947fdf5",
                archive.sha256);
    }
}
