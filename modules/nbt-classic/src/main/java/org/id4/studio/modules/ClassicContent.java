// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.util.List;
import org.id4.studio.modules.ComponentTrial.Entry;

/** Selects projection components from the verified Classic NBT package for a local trial. */
public final class ClassicContent {
    private static final String ZIP_NAME = new NbtClassicModule().archive().filename;
    private static final String PAYLOAD = ZIP_NAME.substring(0, ZIP_NAME.length() - 4) + "/payload/";

    // Sizes and digests from the pinned v154 archive. These are ZIP entry names.
    private static final List<Entry> ENTRIES = List.of(
            new Entry(PAYLOAD + "slot/libNbtAndroidAutoMain.so", 269_160L,
                    "da84af3069104e4aeb081314a5c39ebba415d8f5f50827331b6338edcbe435d2", 3),
            new Entry(PAYLOAD + "slot/nbt_carplay", 5_252_238L,
                    "40a198e063c7f01551e689a9d1d14dd60125b8b87b2f21d86ea5df66b9d0979e", 3),
            new Entry(PAYLOAD + "slot/nbt_decoder", 2_977_083L,
                    "2457ee188ce2e202c2310c61f99922c4a8e066585d3279d4f953a81f89779153", 3),
            new Entry(PAYLOAD + "plugin/libNbtAndroidAuto.so", 13_007L,
                    "43b6acc9b79cc3a65952175236433b66d0c30b260a9913b375137a41eb92c5e9", 3),
            new Entry(PAYLOAD + "slot/NbtAndroidAuto.xml", 42_010L,
                    "acbe0c5456710c0f0d10b774c79b08d4105cb590f329cafb20b589b930942f67", 0),
            new Entry(PAYLOAD + "slot/NbtAndroidAuto_ALL_Images.zip", 22L,
                    "8739c76e681f900923b900c9df0ef75cf421d39cabb54650c4b9ad19b6a76d85", 0),
            new Entry(PAYLOAD + "slot/NbtAndroidAuto_ALL_Texts.zip", 16_262L,
                    "f92059b013c62a25abdc514a8c7d31cc36d365d857648c1dbe65806bb7f0364b", 0),
            new Entry(PAYLOAD + "plugin/NbtAndroidAuto.manifest", 1_050L,
                    "4eab5daa07475d31769e75d4645022225362921dccebf225205a5fc6934a5fb9", 0));

    private ClassicContent() {}

    /** The caller keeps its private archive copy stable until the local trial finishes. */
    public static List<Entry> select(File archive) throws IOException {
        ClassicManifest.inspect(archive);
        return ENTRIES;
    }
}
