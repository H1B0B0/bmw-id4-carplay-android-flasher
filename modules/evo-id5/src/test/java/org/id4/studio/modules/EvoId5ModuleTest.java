// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.ByteArrayInputStream;
import org.id4.studio.modules.ProjectionModule.Support;
import org.id4.studio.modules.ProjectionModule.Target;
import org.junit.Test;

public final class EvoId5ModuleTest {
    private final ProjectionModule module = new EvoId5Module();

    @Test
    public void declaresUnverifiedProjections() {
        assertEquals(Target.EVO_ID5, module.target());
        assertEquals(Support.UNVERIFIED, module.androidAuto());
        assertEquals(Support.UNVERIFIED, module.carPlay());
    }

    @Test
    public void pinsCarPlayEnhancementProjectArchive() throws Exception {
        assertEquals("st1ng / CarPlay Advanced Settings · PolyForm Noncommercial 1.0.0", module.credit());
        assertEquals("https://github.com/st1ng/nbtevo-carplay-advanced/releases/tag/v1.5.3",
                module.reference());
        ProjectionModule.Archive archive = module.archive();
        assertEquals("nbtevo-carplay-advanced.zip", archive.filename);
        assertEquals(934_900L, archive.size);
        assertEquals("3089b0a1e01ea14cfd2c3a678832042264180eac784efb360662fa062adcfd6c",
                archive.sha256);
        assertFalse(archive.matches(new ByteArrayInputStream(new byte[(int) archive.size])));
    }
}
