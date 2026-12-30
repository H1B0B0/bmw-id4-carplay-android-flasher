// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import org.junit.Test;

public final class EvoId6ModuleTest {
    private final ProjectionModule module = new EvoId6Module();

    @Test
    public void declaresSupportForEvoId6() {
        assertEquals(ProjectionModule.Target.EVO_ID6, module.target());
        assertEquals(ProjectionModule.Support.DOCUMENTED, module.androidAuto());
        assertEquals(ProjectionModule.Support.UNVERIFIED, module.carPlay());
    }

    @Test
    public void creditsAndPinsTheUpstreamPluginArchive() throws Exception {
        assertTrue(module.credit().contains("Sq00ky"));
        assertTrue(module.credit().contains("nanaisu"));
        assertTrue(module.credit().contains("PolyForm Noncommercial 1.0.0"));
        assertEquals("https://github.com/Sq00ky/Supra-iDrive6-Android-Auto/releases/tag/v1.9.134",
                module.reference());
        ProjectionModule.Archive archive = module.archive();
        assertEquals("Releases.zip", archive.filename);
        assertEquals(171_474L, archive.size);
        assertEquals("33cc45a391595e26a9ee86a89d03e431e0a0f51cb99f3bea389b36f44a9d5e48",
                archive.sha256);
        assertFalse(archive.matches(new ByteArrayInputStream(new byte[(int) archive.size])));
    }
}
