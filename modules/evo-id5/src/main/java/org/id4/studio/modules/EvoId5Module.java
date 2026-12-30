// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

/** Reference archive for enhancements to existing CarPlay on documented ID5 builds. */
public final class EvoId5Module implements ProjectionModule {
    private static final Archive PACKAGE = new Archive(
            "nbtevo-carplay-advanced.zip", 934_900L,
            "3089b0a1e01ea14cfd2c3a678832042264180eac784efb360662fa062adcfd6c");

    @Override public Target target() { return Target.EVO_ID5; }
    @Override public Support androidAuto() { return Support.UNVERIFIED; }
    @Override public Support carPlay() { return Support.UNVERIFIED; }
    @Override public String credit() { return "st1ng / CarPlay Advanced Settings · PolyForm Noncommercial 1.0.0"; }
    @Override public String reference() {
        return "https://github.com/st1ng/nbtevo-carplay-advanced/releases/tag/v1.5.3";
    }
    @Override public Archive archive() { return PACKAGE; }
}
