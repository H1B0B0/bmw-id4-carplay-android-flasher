package org.id4.studio;

import java.io.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Closed, memory-only model. A simulated restart keeps the fake disk. */
public final class Demo {
    public enum Action { INSTALL, RESTORE, REMOVE, RECOVER }
    public enum Fault { NONE, CORRUPT, DROP_STAGE, DROP_FIRST, DROP_SECOND, REFUSED }
    private static final String AA = Probe.PLUGINS + "NbtAad4";
    private static final String CP = Probe.PLUGINS + "NbtCarPlay4";
    private Map<String,String> disk = new HashMap<>();
    private Map<String,String> journal, backup;
    private static final String MARK = "/.installed-by-nbt-aad";

    private static Map<String,String> fixture() {
        Map<String,String> out = new LinkedHashMap<>();
        out.put(AA + MARK, "demo");
        out.put(CP + MARK, "demo");
        out.put(AA + "/NbtAad4.manifest", "simulated AA");
        out.put(CP + "/NbtCarPlay4.manifest", "simulated CP");
        return out;
    }

    public boolean pending() { return journal != null; }
    public boolean installed() { return disk.equals(fixture()); }
    public boolean hasBackup() { return backup != null; }
    public boolean empty() { return disk.isEmpty(); }

    private static String hash(String data) throws IOException {
        return Catalog.hash(new ByteArrayInputStream(data.getBytes(UTF_8)));
    }

    public synchronized void apply(Action action, boolean confirmed, Fault fault) throws IOException {
        if (!confirmed) throw new IOException();
        if (action == Action.RECOVER && pending()) {
            disk = journal;
            journal = null;
            return;
        }
        if (pending() || (!empty() && !installed())) throw new IOException();
        Map<String,String> desired;
        if (action == Action.INSTALL && empty()) desired = fixture();
        else if (action == Action.REMOVE && installed()) desired = new HashMap<>();
        else if (action == Action.RESTORE && hasBackup()) desired = new HashMap<>(backup);
        else throw new IOException();

        Map<String,String> staged = new LinkedHashMap<>(desired);
        if (fault == Fault.CORRUPT) staged.put(AA + MARK, "bad");
        if (!desired.keySet().equals(staged.keySet())) throw new IOException();
        for (String key : desired.keySet())
            if (!hash(desired.get(key)).equals(hash(staged.get(key)))) throw new IOException();
        journal = new HashMap<>(disk);
        if (fault == Fault.DROP_STAGE) throw new IOException();
        int switched = 0;
        for (String folder : new String[]{AA, CP}) {
            Map<String,String> next = new HashMap<>(disk);
            next.keySet().removeIf(k -> k.startsWith(folder + "/"));
            staged.forEach((k,v) -> { if (k.startsWith(folder + "/")) next.put(k,v); });
            disk = next;
            switched++;
            if (fault == Fault.REFUSED || !staged.equals(desired)) {
                disk = journal;
                journal = null;
                throw new IOException();
            }
            if ((switched == 1 && fault == Fault.DROP_FIRST) ||
                (switched == 2 && fault == Fault.DROP_SECOND)) throw new IOException();
        }
        if (!disk.equals(desired)) {
            disk = journal;
            journal = null;
            throw new IOException();
        }
        backup = journal;
        journal = null;
    }
}
