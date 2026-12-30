package org.id4.studio;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

import static org.id4.studio.DiskChecks.*;
import static org.id4.studio.DiskLab.*;
import static org.id4.studio.DiskLab.Op.*;
import static org.id4.studio.DiskLab.Phase.*;
import static org.id4.studio.DiskLab.Step.*;
import static org.id4.studio.Payload.require;

/** Exercise both catalog profiles using only inert data, even when CI verifies a real ZIP. */
final class SelectionChecks {
    private static void unchanged(DiskLab lab, Task task) throws IOException {
        var before = new RestoreProof.Snapshot(lab.root, true);
        refused(task);
        before.same(lab.root);
    }

    private static void verifyTree(Path root, Payload selected) throws IOException {
        var expected = new HashSet<>(selected.files.keySet());
        expected.addAll(selected.apps);
        try (var tree = Files.walk(root)) {
            for (Path file : (Iterable<Path>)tree.skip(1)::iterator) {
                String name = root.relativize(file).toString();
                require(expected.remove(name));
                if (selected.apps.contains(name)) require(Files.isDirectory(file));
                else require(Arrays.equals(Files.readAllBytes(file), selected.files.get(name)));
            }
        }
        require(expected.isEmpty());
    }

    private static void profile(Payload selected, Payload alternate) throws IOException {
        DiskLab lab = DiskLab.create(sandbox, selected);
        unchanged(lab, () -> lab.apply(1, INSTALL, false, ROOM, NORMAL));
        if (selected.apps.size() == 1) {
            Path foreign = Files.createDirectory(lab.live.resolve("NbtCarPlay4"));
            unchanged(lab, () -> lab.apply(1, INSTALL, true, ROOM, NORMAL));
            Files.delete(foreign);
        }
        List<Step> events = new ArrayList<>();
        lab.apply(1, INSTALL, true, ROOM, events::add);
        require(events.contains(SECOND) == (selected.apps.size() == 2));
        require(Collections.frequency(events, MANIFEST) == selected.apps.size());
        verifyTree(lab.live, selected);
        var pristine = new RestoreProof.Snapshot(lab.live, false);
        Path extra = Files.createDirectory(lab.live.resolve("NbtAad4/wifi"));
        unchanged(lab, () -> lab.apply(2, REMOVE, true, ROOM, NORMAL));
        Files.delete(extra);
        State removed = lab.apply(2, REMOVE, true, ROOM, NORMAL);
        verifyTree(lab.backup(removed), selected);
        // Even when the live tree is empty, the wrong profile cannot read the journal.
        unchanged(lab, () -> new DiskLab(lab.root, alternate, lab.unit()).read());
        unchanged(lab, () -> new DiskLab(lab.root, alternate, lab.unit()).backup(removed));
        lab.apply(3, RESTORE, true, ROOM, NORMAL);
        pristine.same(lab.live);
        refused(() -> lab.apply(4, REMOVE, true, ROOM, drop(FIRST)));
        DiskLab restart = new DiskLab(lab.root, selected, lab.unit());
        unchanged(lab, () -> new DiskLab(lab.root, alternate, lab.unit()).reconnect(true, NORMAL));
        if (selected.apps.size() == 1) {
            Path foreign = Files.createDirectory(lab.live.resolve("NbtCarPlay4"));
            unchanged(lab, () -> restart.reconnect(true, NORMAL));
            Files.delete(foreign);
        }
        require(restart.reconnect(true, NORMAL).phase() == REVERTED);
        pristine.same(lab.live);
        require(restart.reconnect(true, NORMAL).phase() == REVERTED);
        try (var tree = Files.walk(lab.root)) {
            require(tree.noneMatch(p -> {
                String name = p.getFileName().toString();
                return name.equals("wifi") || name.equals("nbt-wifi") ||
                    (selected.apps.size() == 1 && (name.startsWith("NbtCarPlay4") || name.equals("nbt-carplay")));
            }));
        }
    }

    static void run() throws IOException {
        Payload original = new Payload("-");
        Set<String> both = new HashSet<>(original.files.keySet());
        both.remove("NbtAad4/nbt-wifi");
        both.remove("NbtAad4/wifi/wifi-firmware.pack");
        Set<String> aa = new HashSet<>(both);
        aa.removeIf(path -> path.startsWith("NbtCarPlay4/") || path.equals("NbtAad4/nbt-carplay"));
        Payload one = original.selection(aa), two = original.selection(both);
        require(one.files.size() == 9 && two.files.size() == 16);
        require(!one.identity.equals(two.identity) && !two.identity.equals(original.identity));
        require(original.selection(new TreeSet<>(both)).identity.equals(two.identity));
        refused(() -> original.selection(Set.of()));
        refused(() -> original.selection(original.files.keySet()));
        refused(() -> two.selection(aa));
        if (!archive.equals("-")) refused(() -> pkg.selection(aa));
        for (Set<String> paths : List.of(aa, both)) {
            for (String name : paths) {
                Set<String> changed = new HashSet<>(paths);
                changed.remove(name);
                refused(() -> original.selection(changed));
                changed.add("NbtAad4/nbt-wifi");
                refused(() -> original.selection(changed));
            }
        }
        profile(one, two);
        profile(two, one);
        DiskLab tampered = DiskLab.create(sandbox, one);
        one.files.put("NbtAad4/nbt-wifi", new byte[]{1});
        unchanged(tampered, () -> tampered.apply(1, INSTALL, true, ROOM, NORMAL));
        System.out.println("Catalog selections passed: 9 AA / 16 combined, no excluded trees, profile-bound recovery");
    }
}

