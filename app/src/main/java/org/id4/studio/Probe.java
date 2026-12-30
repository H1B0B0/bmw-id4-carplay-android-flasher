// Read-only adaptation of installer/headunit.py, Copyright (C) 2026 Kordoff @ Cars Done.
// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import java.io.*;
import java.util.regex.*;

public final class Probe {
    public static final String CANDIDATE = "NBTevo_E15413A";
    public static final String HOST = "169.254.199.99";
    private static final String OMAP = "/net/hu-omap";
    private static final String DATA = OMAP + "/fs/sda1/opt/hmi/data/ID4";
    public static final String PLUGINS = DATA + "/Plugins/";
    public enum Query {
        ROOT("id -u"), OS("uname -a"),
        EVO("test -d " + OMAP + "/fs/sda0"),
        ID4("test -d " + OMAP + "/fs/sda0/opt/hmi/ID4"),
        USER_DATA("test -d " + DATA),
        VIDEO("test -e " + OMAP + "/fs/sda0/lib/libdce.so.1"),
        ACP("on -f /net/hu-omap ls /dev/i2c/i2c_1/acp"),
        AA_DIR("test -d " + PLUGINS + "NbtAad4"), CP_DIR("test -d " + PLUGINS + "NbtCarPlay4"),
        SPACE("on -f /net/hu-omap df -k /fs/sda1"),
        VERSION("cat " + OMAP + "/fs/sda0/opt/sys/etc/nbt_version.txt");
        public final String command;
        Query(String command) { this.command = command; }
    }

    public interface Reader { String read(Query query) throws IOException; }

    public static final class Unapproved extends IOException {
        public final String firmware;
        Unapproved(String version) { firmware = version; }
    }

    // Accept exactly one complete version field. Never extract a plausible prefix from a label.
    private static final Pattern VERSION_FIELD =
        Pattern.compile("(NBTevo_[A-Z][0-9]{5}[A-Z])(?:\\r?\\n)?");
    public static String versionField(String value) {
        if (value == null) return null;
        Matcher match = VERSION_FIELD.matcher(value);
        return match.matches() ? match.group(1) : null;
    }

    public static void inspect(Reader unit) throws IOException {
        if (!"0".equals(unit.read(Query.ROOT).trim()) ||
            !unit.read(Query.OS).startsWith("QNX ")) throw new IOException();
        for (Query q : new Query[]{Query.EVO, Query.ID4, Query.USER_DATA})
            unit.read(q); // Non-zero command status must throw.
        String version = versionField(unit.read(Query.VERSION));
        for (Query q : new Query[]{Query.AA_DIR, Query.CP_DIR, Query.SPACE}) {
            try { unit.read(q); } catch (IOException optional) { /* unknown */ }
        }
        unit.read(Query.VIDEO);
        unit.read(Query.ACP);
        if (version == null) throw new IOException();
        if (!CANDIDATE.equals(version)) throw new Unapproved(version);
        // Family and release only. No verified HWEL reader or production writer.
    }

    /** A greeting only signals availability. Never use it to establish trust. */
    public static void greeting(InputStream input) throws IOException {
        for (char c : "SSH-2.0-".toCharArray())
            if (input.read() != c) throw new IOException();
    }

    public static boolean accepts(String pinned, String observed) {
        return pinned != null && pinned.matches("SHA256:[A-Za-z0-9+/]{43}") && pinned.equals(observed);
    }
}
