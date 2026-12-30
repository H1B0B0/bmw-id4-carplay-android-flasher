package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class EvoId6ModuleTest {
    private final ProjectionModule module = new EvoId6Module();

    @Test
    public void declaresSupportForEvoId6() {
        assertEquals(ProjectionModule.Target.EVO_ID6, module.target());
        assertEquals(ProjectionModule.Support.DOCUMENTED, module.androidAuto());
        assertEquals(ProjectionModule.Support.UNVERIFIED, module.carPlay());
        assertNull(module.archive());
    }

    @Test
    public void creditsAndPinsTheUpstreamDocumentation() {
        assertTrue(module.credit().contains("nanaisu"));
        assertTrue(module.credit().contains("PolyForm Noncommercial 1.0.0"));
        assertEquals("https://github.com/Sq00ky/Supra-iDrive6-Android-Auto/blob/"
                + "c58e6b3ec1820761d35ab684bbda5bc76cbf5a05/README.md", module.reference());
    }
}
