// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

public final class EvoId5Module implements ProjectionModule {
    @Override public Target target() { return Target.EVO_ID5; }
    @Override public Support androidAuto() { return Support.UNVERIFIED; }
    @Override public Support carPlay() { return Support.UNVERIFIED; }
    @Override public String credit() { return "nanaisu / NBT-AAD"; }
    @Override public String reference() {
        return "https://github.com/Sq00ky/Supra-iDrive6-Android-Auto/blob/"
                + "c58e6b3ec1820761d35ab684bbda5bc76cbf5a05/README.md#a-note-on-bench-setups--retrofits";
    }
}
