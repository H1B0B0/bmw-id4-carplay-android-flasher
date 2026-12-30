package org.id4.studio;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static org.id4.studio.DiskChecks.*;
import static org.id4.studio.DiskLab.*;
import static org.id4.studio.DiskLab.Op.*;
import static org.id4.studio.DiskLab.Phase.*;
import static org.id4.studio.DiskLab.Step.*;

/** Independent Linux oracle. No calls to DiskLab.verify/backup or Payload's hash/mode helpers. */
final class RestoreProof {
    private static final Set<String> BINARIES = Set.of(
        "NbtAad4/nbt-aad-id4", "NbtAad4/nbt-carplay", "NbtAad4/nbt-wifi",
        "NbtAad4/aa.sh", "NbtAad4/libNbtAad4.so", "NbtCarPlay4/libNbtCarPlay4.so");
    private static final String BASIC = "unix:mode,uid,gid";
    private static int comparisons, noChanges, cuts;

    private record Entry(Map<String,Object> attrs, byte[] bytes) {}
    static final class Snapshot {
        private final Map<String,Entry> entries = new TreeMap<>();
        private final boolean strict;

        Snapshot(Path root, boolean strict) throws IOException {
            this.strict = strict;
            String keys = strict ? BASIC + ",ino,ctime,lastModifiedTime,size,nlink" : BASIC;
            try (var tree = Files.walk(root)) {
                for (Path p : (Iterable<Path>)tree::iterator) {
                    var attrs = Files.readAttributes(p, keys, NOFOLLOW_LINKS);
                    byte[] data = Files.isRegularFile(p, NOFOLLOW_LINKS) ? Files.readAllBytes(p) : null;
                    entries.put(root.relativize(p).toString(), new Entry(attrs, data));
                }
            }
        }

        void same(Path root) throws IOException {
            Snapshot now = new Snapshot(root, strict);
            expect(entries.keySet().equals(now.entries.keySet()), "Unexpected paths");
            for (var item : entries.entrySet()) {
                var old = item.getValue();
                var current = now.entries.get(item.getKey());
                expect(old.attrs.equals(current.attrs), "Metadata differs: " + item.getKey());
                expect(Arrays.equals(old.bytes, current.bytes), "Bytes differ: " + item.getKey());
            }
            comparisons++;
        }

        void sameBackup(Path backup) throws IOException {
            // The unrelated sibling belongs to the unit and must never enter a backup.
            Snapshot copy = new Snapshot(backup, false);
            var expected = new TreeSet<>(entries.keySet());
            expected.remove("unrelated");
            expect(copy.entries.keySet().equals(expected), "Wrong backup inventory");
            for (String name : expected) {
                var a = entries.get(name);
                var b = copy.entries.get(name);
                expect(a.attrs.equals(b.attrs) && Arrays.equals(a.bytes, b.bytes),
                    "Backup metadata or bytes differ: " + name);
            }
            comparisons++;
        }
    }

    private static void expect(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    static Snapshot installed(DiskLab lab) throws IOException {
        var owner = Files.readAttributes(lab.root, BASIC, NOFOLLOW_LINKS);
        Snapshot image = new Snapshot(lab.live, false);
        var expected = new TreeSet<>(pkg.files.keySet());
        expected.addAll(List.of("", "NbtAad4", "NbtAad4/wifi", "NbtCarPlay4", "unrelated"));
        expect(image.entries.keySet().equals(expected), "Unexpected live inventory");
        for (var item : image.entries.entrySet()) {
            String name = item.getKey();
            if (name.equals("unrelated")) continue;
            var e = item.getValue();
            boolean file = pkg.files.containsKey(name);
            int mode = file ? (BINARIES.contains(name) ? 0100755 : 0100644) : 0040755;
            expect(e.attrs.get("mode").equals(mode), "Wrong type/mode: " + name);
            expect(e.attrs.get("uid").equals(owner.get("uid")) &&
                e.attrs.get("gid").equals(owner.get("gid")), "Wrong owner: " + name);
            if (file) expect(Arrays.equals(e.bytes, pkg.files.get(name)), "Wrong bytes: " + name);
        }
        return image;
    }

    // Reject only if the entire lab, including journal, lock, scratch space and inode
    // change times, remains unchanged. Access times may change during read-only checks.
    private static void noWrite(DiskLab lab, Task task) throws IOException {
        Snapshot before = new Snapshot(lab.root, true);
        refused(task);
        before.same(lab.root);
        noChanges++;
    }

    private static void refusalsWithoutWrites() throws IOException {
        DiskLab lab = fresh();
        noWrite(lab, () -> lab.apply(1, INSTALL, false, ROOM, NORMAL));
        noWrite(lab, () -> lab.apply(1, INSTALL, true, 0, NORMAL));
        noWrite(lab, () -> lab.apply(1, RESTORE, true, ROOM, NORMAL));
        noWrite(lab, () -> new DiskLab(lab.root, pkg, UUID.randomUUID()));
        lab.apply(1, INSTALL, true, ROOM, NORMAL);
        Snapshot original = installed(lab);
        Task remove = () -> lab.apply(2, REMOVE, true, ROOM, NORMAL);
        noWrite(lab, () -> lab.apply(4, REMOVE, true, ROOM, NORMAL));
        noWrite(lab, () -> lab.apply(2, INSTALL, true, ROOM, NORMAL));
        noWrite(lab, () -> lab.apply(2, REMOVE, false, ROOM, NORMAL));
        Path script = lab.live.resolve("NbtAad4/aa.sh");
        Files.setAttribute(script, "unix:mode", 0644);
        noWrite(lab, remove);
        Files.setAttribute(script, "unix:mode", 0755);
        Path link = Files.createLink(lab.root.resolve("alias"), script);
        noWrite(lab, remove);
        Files.delete(link);
        Path marker = lab.live.resolve("NbtCarPlay4/.installed-by-nbt-aad");
        Path legit = Files.move(marker, lab.root.resolve("saved-marker"));
        noWrite(lab, remove);
        Files.createSymbolicLink(marker, legit);
        noWrite(lab, remove);
        Files.delete(marker);
        Files.move(legit, marker);
        Path extra = FixtureText.write(lab.live.resolve("NbtAad4/ap.bak"), "pending");
        noWrite(lab, remove);
        Files.delete(extra);
        original.same(lab.live);

        refused(() -> lab.apply(2, REMOVE, true, ROOM, drop(FIRST)));
        Path unknown = FixtureText.write(lab.live.resolve("NbtCarPlay4/user-settings"), "keep");
        noWrite(lab, () -> reopen(lab).reconnect(true, NORMAL));
        Files.delete(unknown);
        noWrite(lab, () -> reopen(lab).reconnect(false, NORMAL));
        reopen(lab).reconnect(true, NORMAL);
        original.same(lab.live);

        State deleted = lab.apply(3, REMOVE, true, ROOM, NORMAL);
        Path backup = lab.root.resolve(deleted.tx().toString()).resolve("backup");
        original.sameBackup(backup);
        FixtureText.write(backup.resolve("NbtAad4/aa.sh"), "tampered");
        noWrite(lab, () -> lab.apply(4, RESTORE, true, ROOM, NORMAL));
        FixtureText.write(lab.root.resolve("state"), "bad");
        noWrite(lab, () -> reopen(lab).reconnect(true, NORMAL));
    }

    private static Hook cut(Step point, int occurrence) {
        return new Hook() {
            int seen;
            public void hit(Step event) throws IOException {
                if (event == point && ++seen == occurrence) throw new IOException("Disconnect");
            }
        };
    }

    // Restore in both directions. The original snapshots are taken before removal.
    private static void restoreCut(boolean toInstalled, Step point, int occurrence) throws IOException {
        DiskLab lab = fresh();
        Snapshot empty = new Snapshot(lab.live, false);
        State first = lab.apply(1, INSTALL, true, ROOM, NORMAL);
        Snapshot full = installed(lab);
        State last = toInstalled ? lab.apply(2, REMOVE, true, ROOM, NORMAL) : first;
        Snapshot desired = toInstalled ? full : empty;
        Snapshot before = toInstalled ? empty : full;
        desired.sameBackup(lab.root.resolve(last.tx().toString()).resolve("backup"));
        int seq = last.seq() + 1;
        refused(() -> lab.apply(seq, RESTORE, true, ROOM, cut(point, occurrence)));
        DiskLab next = reopen(lab);
        State recovery = next.reconnect(true, NORMAL);
        if (point == ACK) {
            expect(recovery.phase() == COMMITTED, "Lost ACK must retain commit");
            desired.same(lab.live);
            expect(recovery.equals(next.apply(seq, RESTORE, true, ROOM, NORMAL)), "Replay repeated write");
        } else {
            expect(recovery.phase() == (point == BACKUP || point == STAGED ? COMMITTED : REVERTED),
                "Incorrect pre-commit recovery");
            before.same(lab.live);
        }
        Snapshot stable = new Snapshot(lab.root, true);
        expect(recovery.equals(reopen(lab).reconnect(true, NORMAL)), "Replay changed receipt");
        stable.same(lab.root);
        cuts++;
    }

    static void run() throws IOException {
        refusalsWithoutWrites();
        for (Step step : Step.values()) {
            restoreCut(true, step, 1);
            if (step != MANIFEST) restoreCut(false, step, 1);
            else restoreCut(true, MANIFEST, 2);
        }
        System.out.printf("Independent disk proof: %d restore cuts, %d no-change refusals, " +
            "%d exact tree comparisons (bytes, modes, UID/GID)%n", cuts, noChanges, comparisons);
    }
}

