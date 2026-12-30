// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** CarPlay Advanced 1.5.3 menu files for an app-private replica of the HMI data directory. */
public final class Id5Layout {
    private static final String ARCHIVE_DIRECTORY = "nbtevo-carplay-advanced/plugin/";
    private static final String PLUGIN_DIRECTORY = "Plugins/CarPlayMenu/";
    private static final String LIBRARY = ARCHIVE_DIRECTORY + "libCarPlayMenu.so";
    private static final String DESCRIPTION = ARCHIVE_DIRECTORY + "CarPlayMenu.xml";
    private static final String HUD_LIBRARY = ARCHIVE_DIRECTORY + "libCarPlayMenu-hud.so";
    private static final String HUD_DESCRIPTION = ARCHIVE_DIRECTORY + "CarPlayMenu-hud.xml";
    private static final ComponentTrial.Entry HUD_MENU = new ComponentTrial.Entry(
            HUD_LIBRARY, 168_120L,
            "3717e933cdf010a7afb24ac21c7ac6a921c3ca238316609678a7ec52129161d7", 40);
    private static final ComponentTrial.Entry HUD_XML = new ComponentTrial.Entry(
            HUD_DESCRIPTION, 7_248L,
            "6f693a3d369bca613d91f33407d01ed88832e00153184754142fdcac61d6c84e", 0);

    private Id5Layout() {}

    public static List<ComponentTrial.Entry> select(File archive) throws IOException {
        return Id5Content.select(archive);
    }

    /**
     * Selects the five HUD menu files when explicitly requested. The upstream menu requires A4A
     * and working CarPlay. Route guidance uses separate components outside this layout.
     */
    public static List<ComponentTrial.Entry> select(File archive, boolean hudOnly) throws IOException {
        List<ComponentTrial.Entry> standard = select(archive);
        if (!hudOnly) return standard;

        List<ComponentTrial.Entry> hud = new ArrayList<>(standard.size());
        for (ComponentTrial.Entry entry : standard) {
            hud.add(switch (entry.name) {
                case LIBRARY -> HUD_MENU;
                case DESCRIPTION -> HUD_XML;
                default -> entry;
            });
        }
        return Collections.unmodifiableList(hud);
    }

    /** Returns the canonical menu path relative to the private HMI data replica. */
    public static String relative(ComponentTrial.Entry entry) {
        if (entry == null || entry.name == null) {
            throw new IllegalArgumentException("Missing ID5 menu entry");
        }
        return PLUGIN_DIRECTORY + switch (entry.name) {
            case LIBRARY, HUD_LIBRARY -> "libCarPlayMenu.so";
            case DESCRIPTION, HUD_DESCRIPTION -> "CarPlayMenu.xml";
            case ARCHIVE_DIRECTORY + "CarPlayMenu_ALL_Images.zip" -> "CarPlayMenu_ALL_Images.zip";
            case ARCHIVE_DIRECTORY + "CarPlayMenu_ALL_Texts.zip" -> "CarPlayMenu_ALL_Texts.zip";
            case ARCHIVE_DIRECTORY + "CarPlayMenu.manifest" -> "CarPlayMenu.manifest";
            default -> throw new IllegalArgumentException("Unknown ID5 menu entry");
        };
    }
}
