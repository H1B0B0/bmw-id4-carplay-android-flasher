package org.id4.studio;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import static org.id4.studio.DiskLab.*;
import static org.id4.studio.DiskLab.Op.*;
import static org.id4.studio.DiskLab.Phase.*;
import static org.id4.studio.DiskLab.Step.*;
import static org.id4.studio.Payload.require;

public final class DiskChecks {
    static final long ROOM = Long.MAX_VALUE;
    static Payload pkg;
    static Path sandbox;
    static String archive;
    static int refusals;
    interface Task { void run() throws IOException; }

    static void refused(Task task) throws IOException {
        try { task.run(); throw new AssertionError("Expected refusal"); }
        catch (IOException expected) { refusals++; }
    }

    static Hook drop(Step point) {
        return event -> { if (event == point) throw new IOException("Simulated disconnect"); };
    }

    static DiskLab fresh() throws IOException {
        DiskLab lab = DiskLab.create(sandbox, pkg);
        FixtureText.write(lab.live.resolve("unrelated"), "keep");
        return lab;
    }

    static DiskLab reopen(DiskLab lab) throws IOException {
        require(FixtureText.read(lab.live.resolve("unrelated")).equals("keep"));
        return new DiskLab(lab.root, pkg, lab.unit());
    }

    static void interruptions() throws IOException {
        for (Op op : List.of(INSTALL, REMOVE)) {
            for (Step step : Step.values()) {
                if (op == REMOVE && step == MANIFEST) continue;
                DiskLab lab = fresh();
                boolean before = op == REMOVE;
                if (before) lab.apply(1, INSTALL, true, ROOM, NORMAL);
                int seq = before ? 2 : 1;
                refused(() -> lab.apply(seq, op, true, ROOM, drop(step)));
                DiskLab next = reopen(lab);
                refused(() -> next.reconnect(false, NORMAL));
                if (next.read().phase() == PENDING)
                    refused(() -> next.apply(seq, op, true, ROOM, NORMAL));
                State result = next.reconnect(true, NORMAL);
                require(result.equals(reopen(next).reconnect(true, NORMAL)));
                next.verify(next.live, step == ACK ? !before : before);
                if (step == ACK || result.phase() == REVERTED)
                    require(result.equals(next.apply(seq, op, true, ROOM, NORMAL)));
                System.out.println("Recovered " + op + " at " + step + " -> " + result.phase());
            }
        }
    }

    static void checks() throws IOException {
        DiskLab lab = fresh();
        State empty = lab.read();
        refused(() -> lab.apply(1, INSTALL, false, ROOM, NORMAL));
        refused(() -> lab.apply(1, INSTALL, true, 100, NORMAL));
        require(empty.equals(lab.read()));
        try (var list = Files.list(lab.root)) { require(list.count() == 4); }
        refused(() -> new DiskLab(lab.root, pkg, UUID.randomUUID()));
        State first = lab.apply(1, INSTALL, true, ROOM, NORMAL);
        require(first.equals(reopen(lab).apply(1, INSTALL, true, ROOM, NORMAL)));
        lab.verify(lab.live, true);
        Path aa = lab.live.resolve("NbtAad4");
        Path marker = aa.resolve(".installed-by-nbt-aad");
        Path script = aa.resolve("aa.sh");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rw-r--r--"));
        refused(() -> lab.apply(2, REMOVE, true, ROOM, NORMAL));
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwxr-xr-x"));
        FixtureText.write(aa.resolve("ap.bak"), "pending hotspot");
        refused(() -> lab.apply(2, REMOVE, true, ROOM, NORMAL));
        Files.delete(aa.resolve("ap.bak"));
        Files.delete(marker);
        refused(() -> lab.apply(2, REMOVE, true, ROOM, NORMAL));
        Files.createSymbolicLink(marker, script);
        refused(() -> lab.apply(2, REMOVE, true, ROOM, NORMAL));
        Files.delete(marker);
        Files.write(marker, pkg.files.get("NbtAad4/.installed-by-nbt-aad"));
        Files.setPosixFilePermissions(marker, PosixFilePermissions.fromString("rw-r--r--"));
        State removed = lab.apply(2, REMOVE, true, ROOM, NORMAL);
        lab.verify(lab.live, false);
        lab.backup(removed);
        refused(() -> lab.apply(3, RESTORE, true, ROOM, drop(MANIFEST)));
        require(reopen(lab).reconnect(true, NORMAL).phase() == REVERTED);
        lab.verify(lab.live, false);

        DiskLab restore = fresh();
        restore.apply(1, INSTALL, true, ROOM, NORMAL);
        restore.apply(2, REMOVE, true, ROOM, NORMAL);
        reopen(restore).apply(3, RESTORE, true, ROOM, NORMAL);
        restore.verify(restore.live, true);
        State deleted = restore.apply(4, REMOVE, true, ROOM, NORMAL);
        FixtureText.write(restore.backup(deleted).resolve("NbtAad4/aa.sh"), "damaged");
        refused(() -> restore.apply(5, RESTORE, true, ROOM, NORMAL));
        restore.verify(restore.live, false);
        FixtureText.write(restore.root.resolve("state"), "bad");
        refused(() -> reopen(restore).reconnect(true, NORMAL));
    }

    static void failures() throws IOException {
        DiskLab lab = fresh();
        refused(() -> lab.apply(1, INSTALL, true, ROOM, step -> {
            if (step == STAGED) try (var children = Files.list(lab.root)) {
                Path tx = children.filter(p -> Files.exists(p.resolve("stage"))).findFirst().orElseThrow();
                FixtureText.write(tx.resolve("stage/NbtAad4/aa.sh"), "tampered");
            }
        }));
        lab.verify(lab.live, false);
        require(lab.read().phase() == READY);
        // Remove the second staged source to make the actual second rename fail.
        try {
            lab.apply(1, INSTALL, true, ROOM, step -> {
                if (step == FIRST) {
                    Path stage = lab.root.resolve(lab.read().tx().toString()).resolve("stage");
                    Files.move(stage.resolve("NbtCarPlay4"), stage.resolve("disconnected"));
                }
            });
            throw new AssertionError();
        } catch (NoSuchFileException expected) {
            require(lab.read().phase() == PENDING);
        }
        reopen(lab).reconnect(true, NORMAL);
        lab.verify(lab.live, false);
        System.out.println("Real second rename failure recovered");
    }

    static void processCrash() throws Exception {
        DiskLab lab = fresh();
        lab.apply(1, INSTALL, true, ROOM, NORMAL);
        RestoreProof.Snapshot expected = RestoreProof.installed(lab);
        var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
            "-cp", System.getProperty("java.class.path"), DiskChecks.class.getName(),
            archive, lab.root.toString(), lab.unit().toString()).inheritIO().start();
        require(process.waitFor() == 72 && lab.read().phase() == PENDING);
        refused(() -> reopen(lab).reconnect(true, drop(FIRST)));
        require(reopen(lab).reconnect(true, NORMAL).phase() == REVERTED);
        reopen(lab).verify(lab.live, true);
        expected.same(lab.live);
        System.out.println("Child JVM halt + interrupted rollback recovered");
    }

    public static void main(String[] args) throws Exception {
        archive = args[0];
        pkg = new Payload(archive);
        if (args.length == 3) {
            DiskLab child = new DiskLab(Path.of(args[1]), pkg, UUID.fromString(args[2]));
            child.apply(2, REMOVE, true, ROOM, step -> {
                if (step == FIRST) Runtime.getRuntime().halt(72);
            });
            throw new AssertionError();
        }
        sandbox = Files.createTempDirectory(Path.of(args[1]), "transactions-");
        checks();
        failures();
        interruptions();
        processCrash();
        RestoreProof.run();
        SelectionChecks.run();
        System.out.println("Disk lab passed, 18 plugin files, " + refusals + " expected refusals/faults");
    }
}
