// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.id4.studio.modules.ProjectionModule.Support;
import org.id4.studio.modules.ProjectionModule.Target;
import org.junit.Test;

public final class EvoId5ModuleTest {
    private final ProjectionModule module = new EvoId5Module();

    @Test
    public void declaresUnverifiedProjectionsWithoutAnArchive() {
        assertEquals(Target.EVO_ID5, module.target());
        assertEquals(Support.UNVERIFIED, module.androidAuto());
        assertEquals(Support.UNVERIFIED, module.carPlay());
        assertNull(module.archive());
    }

    @Test
    public void linksToPinnedUpstreamLimits() {
        assertEquals("nanaisu / NBT-AAD", module.credit());
        assertEquals("https://github.com/Sq00ky/Supra-iDrive6-Android-Auto/blob/"
                + "c58e6b3ec1820761d35ab684bbda5bc76cbf5a05/README.md#a-note-on-bench-setups--retrofits",
                module.reference());
    }
}
