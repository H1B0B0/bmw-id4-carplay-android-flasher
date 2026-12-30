// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

public final class EvoId4Module implements ProjectionModule {
    private static final Archive PACKAGE = new Archive("NBT-Evo-ID4-1.7.2-beta-manual.zip", 3_171_886L,
            "48e5e56c31e22937bc0c421a8cbdf399b0e7732d78e187a47f5b5f64e947fdf5");

    @Override public Target target() { return Target.EVO_ID4; }
    @Override public Support androidAuto() { return Support.EMBEDDED_PREVIEW; }
    @Override public Support carPlay() { return Support.EMBEDDED_PREVIEW; }
    @Override public String credit() { return "Kordoff / Cars Done · PolyForm Noncommercial + GPLv3"; }
    @Override public String reference() {
        return "https://github.com/cars-done/NBT-EVO-ID4-AACP/tree/55ecde617c2fc496a0893a643c98ee1f75e1bea6";
    }
    @Override public Archive archive() { return PACKAGE; }
}
