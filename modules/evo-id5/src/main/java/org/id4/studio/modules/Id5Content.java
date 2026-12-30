// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** Selects the standard CarPlay Advanced menu components for a local rehearsal. */
public final class Id5Content {
    private static final String DIRECTORY = "nbtevo-carplay-advanced/plugin/";
    private static final List<ComponentTrial.Entry> COMPONENTS = List.of(
            new ComponentTrial.Entry(DIRECTORY + "libCarPlayMenu.so", 194_852L,
                    "fe2a4cea7b850e832cb24d048bc6d22c23e88d524c2ce37934d20de974072c63", 40),
            new ComponentTrial.Entry(DIRECTORY + "CarPlayMenu.xml", 8_651L,
                    "2901935689d240d12e73a8d2721bc9f347c23a7c80d6e93b0127679b634182ab", 0),
            new ComponentTrial.Entry(DIRECTORY + "CarPlayMenu_ALL_Images.zip", 2_265L,
                    "b5dd88877cfa1d7858c02537d835fb6f804285d731bee17c739df407dcaa89fd", 0),
            new ComponentTrial.Entry(DIRECTORY + "CarPlayMenu_ALL_Texts.zip", 6_500L,
                    "06e81019fcf30ccab1ca2782d4fcf12807259c473872183a52cb626c9f165f79", 0),
            new ComponentTrial.Entry(DIRECTORY + "CarPlayMenu.manifest", 572L,
                    "b9d9efc471b7ccd81043dc34a0a27d83e2a9493727f2f849f5a30dfb4833e4f0", 0));

    private Id5Content() {}

    public static List<ComponentTrial.Entry> select(File archive) throws IOException {
        Id5Inventory.inspect(archive);
        return COMPONENTS;
    }
}
