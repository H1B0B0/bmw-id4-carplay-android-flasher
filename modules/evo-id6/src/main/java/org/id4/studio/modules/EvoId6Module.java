// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

/** NBT-AAD plugin ZIP only. The documented Android Auto project requires existing CarPlay. */
public final class EvoId6Module implements ProjectionModule {
    private static final Archive PACKAGE = new Archive(
            "Releases.zip", 171_474L,
            "33cc45a391595e26a9ee86a89d03e431e0a0f51cb99f3bea389b36f44a9d5e48");

    @Override
    public Target target() {
        return Target.EVO_ID6;
    }

    @Override
    public Support androidAuto() {
        return Support.DOCUMENTED;
    }

    @Override
    public Support carPlay() {
        return Support.UNVERIFIED;
    }

    @Override
    public String credit() {
        return "Sq00ky / NBT-AAD (© 2026 nanaisu) · PolyForm Noncommercial 1.0.0";
    }

    @Override
    public String reference() {
        return "https://github.com/Sq00ky/Supra-iDrive6-Android-Auto/releases/tag/v1.9.134";
    }

    @Override
    public Archive archive() {
        return PACKAGE;
    }
}
