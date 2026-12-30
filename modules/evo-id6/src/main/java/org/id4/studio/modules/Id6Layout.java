// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Layout for the private laboratory volume. The plugin and its resource archives stay together. */
public final class Id6Layout {
    private static final String PLUGIN_DIR = "Plugins/NbtAad/";
    private static final String MANIFEST = Id6Content.ROOT + "NbtAad.manifest";

    private Id6Layout() {}

    public static List<ComponentTrial.Entry> select(File archive) throws IOException {
        List<ComponentTrial.Entry> plan = Id6Content.select(archive);
        if (plan.size() != 5 || !MANIFEST.equals(plan.get(plan.size() - 1).name)) {
            throw new IOException("Unexpected ID6 plugin plan");
        }
        Set<String> destinations = new HashSet<>();
        try (ZipFile zip = new ZipFile(archive)) {
            for (ComponentTrial.Entry entry : plan) {
                ZipEntry member = zip.getEntry(entry.name);
                if (member == null || member.isDirectory() || member.getSize() != entry.size
                        || !destinations.add(relative(entry))) {
                    throw new IOException("Invalid ID6 plugin component");
                }
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid ID6 plugin layout", e);
        }
        return plan;
    }

    /** Returns the private-volume destination for an exact member of the pinned content plan. */
    public static String relative(ComponentTrial.Entry entry) {
        if (entry == null || entry.name == null || !entry.name.startsWith(Id6Content.ROOT)) {
            throw new IllegalArgumentException("Unrecognized ID6 plugin component");
        }
        String basename = entry.name.substring(Id6Content.ROOT.length());
        if (basename.matches("[A-Za-z0-9_]+\\.[A-Za-z0-9]+")) {
            for (ComponentTrial.Entry expected : Id6Content.COMPONENTS) {
                if (expected.name.equals(entry.name) && expected.size == entry.size
                        && expected.machine == entry.machine && expected.sha256.equals(entry.sha256)) {
                    return PLUGIN_DIR + basename;
                }
            }
        }
        throw new IllegalArgumentException("Unrecognized ID6 plugin component");
    }
}
