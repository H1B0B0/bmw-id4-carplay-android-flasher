// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.id4.studio.DiskLab.*;
import static org.id4.studio.DiskLab.Op.*;
import static org.id4.studio.DiskLab.Phase.*;
import static org.id4.studio.DiskChecks.*;
import static org.id4.studio.Payload.require;

/** Interrupt at the filesystem boundary, before the caller sees a successful move. */
public final class CatalogRecovery {
    private static int cuts;
    private static void interrupt(Payload selection, Op op, boolean installed, int after)
            throws IOException {
        DiskLab lab = DiskLab.create(sandbox, selection);
        FixtureText.write(lab.live.resolve("unrelated"), "preserve");
        int step = 1;
        if (installed || op == RESTORE) lab.apply(step++, INSTALL, true, ROOM, NORMAL);
        if (!installed && op == RESTORE) lab.apply(step++, REMOVE, true, ROOM, NORMAL);
        var before = new RestoreProof.Snapshot(lab.live, false);
        final int seq = step;
        final int[] moves = {0};
        DiskLab broken = new DiskLab(lab.root, selection, lab.unit(), (from, to) -> {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
            if (++moves[0] == after) throw new IOException("rename reply lost");
        });
        refused(() -> broken.apply(seq, op, true, ROOM, NORMAL));
        State interrupted = lab.read();
        require(moves[0] == after && interrupted.phase() == PENDING);
        before.sameBackup(lab.backup(interrupted));
        var pending = new RestoreProof.Snapshot(lab.root, true);
        refused(() -> lab.reconnect(false, NORMAL));
        pending.same(lab.root);
        // Interrupt recovery as well, then retry from a fresh coordinator.
        refused(() -> lab.reconnect(true, drop(Step.FIRST)));
        DiskLab next = new DiskLab(lab.root, selection, lab.unit());
        State result = next.reconnect(true, NORMAL);
        require(result.phase() == REVERTED);
        before.same(next.live);
        before.sameBackup(next.backup(result));
        var stable = new RestoreProof.Snapshot(next.root, true);
        require(result.equals(next.apply(seq, op, true, ROOM, NORMAL)));
        require(result.equals(next.reconnect(true, NORMAL)));
        stable.same(next.root);
        cuts++;
    }

    public static void main(String[] args) throws IOException {
        run(Path.of(args[0]), new Payload("-"));
    }

    static void run(Path parent, Payload all) throws IOException {
        cuts = 0;
        sandbox = Files.createTempDirectory(parent, "rename-cuts-");
        Set<String> files = new HashSet<>(all.files.keySet());
        files.remove("NbtAad4/nbt-wifi");
        files.remove("NbtAad4/wifi/wifi-firmware.pack");
        for (int size : List.of(16, 9)) {
            if (size == 9) files.removeIf(p -> p.startsWith("NbtCarPlay4/") || p.equals("NbtAad4/nbt-carplay"));
            Payload profile = all.selection(files);
            require(profile.files.size() == size);
            for (boolean installed : List.of(false, true)) {
                int count = profile.apps.size() * (installed ? 2 : 3);
                for (int move = 1; move <= count; move++) {
                    interrupt(profile, installed ? REMOVE : INSTALL, installed, move);
                    interrupt(profile, RESTORE, installed, move);
                }
            }
        }
        require(cuts == 30);
        System.out.println("PASS: 30 lost rename replies, 30 interrupted rollbacks, 30 stable replays");
    }
}
