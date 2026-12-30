// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static org.id4.studio.DiskChecks.*;
import static org.id4.studio.DiskLab.*;
import static org.id4.studio.DiskLab.Op.*;
import static org.id4.studio.DiskLab.Phase.*;
import static org.id4.studio.Payload.require;
import static org.id4.studio.RecoveryVault.*;
import static org.id4.studio.RecoveryVault.Point.*;

public final class RecoveryVaultTest {
    static int denials;
    private static Signal interrupt(Point wanted, IOException interruption) {
        return point -> { if (point == wanted) throw interruption; };
    }

    private static void expectInterruption(IOException expected, Task task) throws IOException {
        try {
            task.run();
        } catch (IOException actual) {
            if (actual != expected) throw actual;
            return;
        }
        throw new AssertionError("Expected the injected interruption", expected);
    }

    private static void noWrite(DiskLab lab, Path store, Task task) throws IOException {
        var target = new RestoreProof.Snapshot(lab.root, true);
        var vault = new RestoreProof.Snapshot(store, true);
        refused(task);
        target.same(lab.root);
        vault.same(store);
        denials++;
    }

    private static DiskLab installed(Path sandbox, Payload p) throws IOException {
        var lab = DiskLab.create(sandbox, p);
        FixtureText.write(lab.live.resolve("unrelated"), "keep");
        lab.apply(1, INSTALL, true, ROOM, NORMAL);
        return lab;
    }

    private static RecoveryVault open(DiskLab lab, Path store, Payload sel) throws IOException {
        return new RecoveryVault(store, lab.root, lab.unit(), sel);
    }

    private static void lostCopy(Path sandbox, Payload p, Payload other, boolean pending) throws IOException {
        var lab = installed(sandbox, p);
        var original = new RestoreProof.Snapshot(lab.live, false);
        Path store = Files.createTempDirectory(sandbox, "id4-vault-");
        var lostConnection = new IOException("lost connection after first move");
        Hook hook = step -> {
            if (step == Step.PREPARED) open(lab, store, p).checkpoint(true, ROOM, OK);
            if (pending && step == Step.FIRST) throw lostConnection;
        };
        if (pending) {
            expectInterruption(lostConnection, () -> lab.apply(2, REMOVE, true, ROOM, hook));
            require(Files.notExists(lab.live.resolve("NbtAad4"), NOFOLLOW_LINKS));
        } else lab.apply(2, REMOVE, true, ROOM, hook);
        var s = lab.read();
        require(s.phase() == (pending ? PENDING : COMMITTED));
        Path published = open(lab, store, p).published(s);
        Path copy = published.resolve("backup");
        original.sameBackup(copy);
        // The old local backup becomes unreachable to the coordinator.
        Path missing = lab.backup(s);
        Files.move(missing, sandbox.resolve("lost-" + UUID.randomUUID()), StandardCopyOption.ATOMIC_MOVE);
        noWrite(lab, store, () -> open(lab, store, p).repair(s, false, ROOM, OK));
        noWrite(lab, store, () -> open(lab, store, p).repair(s, true, 0, OK));
        noWrite(lab, store, () -> open(lab, store, other).repair(s, true, ROOM, OK));
        noWrite(lab, store, () -> open(lab, store, p).repair(s.finish(REVERTED), true, ROOM, OK));
        var otherUnit = installed(sandbox, p);
        noWrite(otherUnit, store, () -> open(otherUnit, store, p).repair(s, true, ROOM, OK));
        Path tx = missing.getParent();
        var txPermissions = Files.getPosixFilePermissions(tx, NOFOLLOW_LINKS);
        Files.setPosixFilePermissions(tx, PosixFilePermissions.fromString("rwx------"));
        try {
            noWrite(lab, store, () -> open(lab, store, p).repair(s, true, ROOM, OK));
        } finally {
            Files.setPosixFilePermissions(tx, txPermissions);
        }
        Path probe = copy.resolve("NbtAad4/aa.sh");
        byte[] originalBytes = Files.readAllBytes(probe);
        FixtureText.write(probe, "changed");
        noWrite(lab, store, () -> open(lab, store, p).repair(s, true, ROOM, OK));
        Files.write(probe, originalBytes);
        Path receipt = published.resolve("receipt");
        byte[] saved = Files.readAllBytes(receipt);
        FixtureText.write(receipt, "wrong transaction");
        noWrite(lab, store, () -> open(lab, store, p).repair(s, true, ROOM, OK));
        Files.write(receipt, saved);
        Files.createSymbolicLink(missing, copy);
        noWrite(lab, store, () -> open(lab, store, p).repair(s, true, ROOM, OK));
        Files.delete(missing);
        var stable = new RestoreProof.Snapshot(lab.live, true);
        var copied = new IOException("interrupted after copying backup for repair");
        expectInterruption(copied, () -> open(lab, store, p).repair(s, true, ROOM, interrupt(COPIED, copied)));
        require(Files.notExists(missing));
        var repaired = new IOException("interrupted after publishing repaired backup");
        expectInterruption(repaired, () -> open(lab, store, p).repair(s, true, ROOM, interrupt(REPAIRED, repaired)));
        original.sameBackup(lab.backup(s));
        var recovered = new RestoreProof.Snapshot(lab.root, true);
        open(lab, store, p).repair(s, true, ROOM, OK);
        recovered.same(lab.root);
        stable.same(lab.live);
        var fresh = new DiskLab(lab.root, p, lab.unit());
        if (pending) require(fresh.reconnect(true, NORMAL).phase() == REVERTED);
        else require(fresh.apply(3, RESTORE, true, ROOM, step -> {
            if (step == Step.PREPARED) open(fresh, store, p).checkpoint(true, ROOM, OK);
        }).phase() == COMMITTED);
        original.same(fresh.live);
        original.sameBackup(copy);
        noWrite(fresh, store, () -> open(fresh, store, p).repair(s, true, ROOM, OK));
    }

    private static void interruptedCheckpoint(Path sandbox, Payload p, Point cut) throws IOException {
        var lab = installed(sandbox, p);
        State stale = lab.read().finish(PENDING);
        Path store = Files.createTempDirectory(sandbox, "id4-vault-");
        var original = new RestoreProof.Snapshot(lab.live, true);
        var interruption = new IOException("interrupted checkpoint at " + cut);
        expectInterruption(interruption, () -> lab.apply(2, REMOVE, true, ROOM, step -> {
            if (step == Step.PREPARED) open(lab, store, p).checkpoint(true, ROOM, interrupt(cut, interruption));
        }));
        State state = lab.read();
        require(state.phase() == PENDING);
        original.same(lab.live);
        var vault = open(lab, store, p);
        require(Files.exists(vault.published(state)) == (cut == PUBLISHED));
        noWrite(lab, store, () -> vault.resumeCheckpoint(state, false, ROOM, OK));
        noWrite(lab, store, () -> vault.resumeCheckpoint(stale, true, ROOM, OK));
        if (cut == COPIED) noWrite(lab, store, () -> vault.resumeCheckpoint(state, true, 0, OK));
        vault.resumeCheckpoint(state, true, ROOM, OK);
        var copied = new RestoreProof.Snapshot(store, true);
        open(lab, store, p).resumeCheckpoint(state, true, ROOM, OK);
        copied.same(store);
        require(lab.reconnect(true, NORMAL).phase() == REVERTED);
        original.same(lab.live);
    }

    public static void main(String[] args) throws IOException {
        run(Path.of(args[0]), new Payload("-"));
    }

    static void run(Path parent, Payload all) throws IOException {
        denials = 0;
        Path sandbox = Files.createTempDirectory(parent, "second-copy-").toRealPath();
        Set<String> both = new HashSet<>(all.files.keySet());
        both.remove("NbtAad4/nbt-wifi");
        both.remove("NbtAad4/wifi/wifi-firmware.pack");
        Set<String> aa = new HashSet<>(both);
        aa.removeIf(s -> s.startsWith("NbtCarPlay4/") || s.equals("NbtAad4/nbt-carplay"));
        var one = all.selection(aa);
        var two = all.selection(both);
        for (var selected : List.of(one, two)) {
            for (boolean pending : List.of(true, false))
                lostCopy(sandbox, selected, selected == one ? two : one, pending);
            interruptedCheckpoint(sandbox, selected, COPIED);
            interruptedCheckpoint(sandbox, selected, PUBLISHED);
        }
        require(denials == 50);
        System.out.println("PASS: 4 missing backup repairs, 4 checkpoint interruptions, " +
                denials + " refusals with no changes to the target or second copy");
    }
}
