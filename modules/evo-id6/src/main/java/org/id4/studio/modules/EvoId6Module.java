package org.id4.studio.modules;

public final class EvoId6Module implements ProjectionModule {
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
        return "NBT-AAD (© 2026 nanaisu), PolyForm Noncommercial 1.0.0";
    }

    @Override
    public String reference() {
        return "https://github.com/Sq00ky/Supra-iDrive6-Android-Auto/blob/"
                + "c58e6b3ec1820761d35ab684bbda5bc76cbf5a05/README.md";
    }
}
