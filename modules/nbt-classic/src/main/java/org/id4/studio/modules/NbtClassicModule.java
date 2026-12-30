// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

/** Original NBT. The external package is neither included nor executed. */
public final class NbtClassicModule implements ProjectionModule {
    private static final String VERSION = "2026.12.25.154-0d6c4616";
    private static final Archive PACKAGE = new Archive(
        "NBT-AndroidAuto-Installer-" + VERSION + "-python.zip", 5_694_003L,
        "f8a397a5ad32abea1086c9c0bcce84035cc0093f1bfc6d5bfe4f18593c0bb464");

    @Override public Target target() { return Target.NBT_CLASSIC; }
    @Override public Support androidAuto() { return Support.LOCAL_AUDIT; }
    @Override public Support carPlay() { return Support.LOCAL_AUDIT; }
    @Override public String credit() { return "valinet / nbt-aacp · PolyForm Noncommercial + GPLv3"; }
    @Override public String reference() {
        return "https://github.com/valinet/nbt-aacp/releases/tag/v" + VERSION;
    }
    @Override public Archive archive() { return PACKAGE; }
}
