// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** Components of the pinned NBT-AAD release for the local storage rehearsal. */
public final class Id6Content {
    static final String ROOT = "Releases/";
    private static final int ARM = 40;
    static final List<ComponentTrial.Entry> COMPONENTS = List.of(
            new ComponentTrial.Entry(ROOT + "libNbtAad.so", 189_089L,
                    "cb2f20776cf357572ee7f54f37e780eaa88adc23a1d25734609faf876f5d48ef", ARM),
            new ComponentTrial.Entry(ROOT + "NbtAad.xml", 40_200L,
                    "ec85eee05042d007f5a94ae9fea90cd8c55d4452d202b1719a22044693395004", 0),
            new ComponentTrial.Entry(ROOT + "NbtAad_ALL_Images.zip", 55_671L,
                    "da0fb3717589b09530f32b988b99b3bc88070f4f54c872d81547a54b3a1a364a", 0),
            new ComponentTrial.Entry(ROOT + "NbtAad_ALL_Texts.zip", 28_887L,
                    "da5da0b18a0ca3ac50218b1629fd39a3fb1aff6f24a932a058dc4aa5acdc587c", 0),
            new ComponentTrial.Entry(ROOT + "NbtAad.manifest", 568L,
                    "cc09123717fea5c41698c1ff4c08b4cd5dde620fda1b3d00b0e8699a3c621af2", 0));

    private Id6Content() {}

    public static List<ComponentTrial.Entry> select(File archive) throws IOException {
        if (Id6Inventory.inspect(archive) != COMPONENTS.size()) {
            throw new IOException("Unexpected ID6 component count");
        }
        return COMPONENTS;
    }
}
