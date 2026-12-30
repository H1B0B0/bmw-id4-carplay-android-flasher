// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.util.stream.Collectors;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardOpenOption.*;
import static org.id4.studio.DiskLab.*;
import static org.id4.studio.DiskLab.Phase.*;
import static org.id4.studio.Payload.require;

/**
 * Host-only second copy for inert catalog fixtures. No arbitrary target, remote API,
 * production payload or recovery of unknown installations. A healthy journal and
 * local receipt are required even if the original backup directory is lost.
 */
final class RecoveryVault {
    enum Point { COPIED, PUBLISHED, REPAIRED }
    interface Signal { void hit(Point p) throws IOException; }
    static final Signal OK = point -> {};
    private final Path store;
    private final DiskLab target;
    private final Payload selected;

    RecoveryVault(Path store, Path root, UUID unit, Payload selected) throws IOException {
        require(!selected.wifi);
        selected.checkSelection();
        require(store.getFileName().toString().startsWith("id4-vault-"));
        require(Files.isDirectory(store, NOFOLLOW_LINKS) && store.toRealPath().equals(store.toAbsolutePath()));
        require(Files.getPosixFilePermissions(store).equals(PosixFilePermissions.fromString("rwx------")));
        require(root.toRealPath().equals(root.toAbsolutePath()) && root.getParent().equals(store.getParent()));
        require(Files.getOwner(root).equals(Files.getOwner(store)));
        this.target = new DiskLab(root, selected, unit);
        this.store = store;
        this.selected = selected;
    }

    private static String readReceipt(Path p) throws IOException {
        require(Files.isRegularFile(p, NOFOLLOW_LINKS) && Files.size(p) < 512 &&
                (int)Files.getAttribute(p, "unix:nlink", NOFOLLOW_LINKS) == 1 &&
                ((int)Files.getAttribute(p, "unix:mode", NOFOLLOW_LINKS) & 07777) == 0600);
        return FixtureText.read(p);
    }

    private String binding(State state) throws IOException {
        require(state.equals(target.read()) && state.seq() > 0 &&
                (state.phase() == PENDING || state.phase() == COMMITTED));
        return String.join("\n", "id4-fixture-backup/1", target.unit().toString(), selected.identity,
                Integer.toString(state.seq()), state.op().name(), target.checkedReceipt(state));
    }

    // No recursive import of arbitrary files, even from a previously verified backup.
    private void verify(Path p, boolean full) throws IOException {
        target.verify(p, full);
        try (var paths = Files.list(p)) {
            Set<String> names = paths.map(x -> x.getFileName().toString()).collect(Collectors.toSet());
            require(names.equals(full ? new HashSet<>(selected.apps) : Set.of()));
        }
    }

    private static void makeDir(Path dir) throws IOException {
        Files.createDirectory(dir);
        Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwxr-xr-x"));
    }

    private void copy(Path from, Path to, boolean full) throws IOException {
        verify(from, full);
        makeDir(to);
        if (full) {
            for (String name : selected.apps) makeDir(to.resolve(name));
            for (String name : selected.files.keySet()) {
                Path dest = to.resolve(name);
                byte[] bytes = Files.readAllBytes(from.resolve(name));
                require(Arrays.equals(bytes, selected.files.get(name)));
                Files.write(dest, bytes, CREATE_NEW, WRITE);
                Files.setPosixFilePermissions(dest, PosixFilePermissions.fromString(Payload.mode(name)));
                try (var out = FileChannel.open(dest, WRITE, NOFOLLOW_LINKS)) { out.force(true); }
            }
            for (String name : selected.apps) sync(to.resolve(name));
        }
        sync(to);
        verify(to, full);
        new RestoreProof.Snapshot(from, false).same(to);
    }

    Path published(State state) { return store.resolve(state.tx().toString()); }

    private Path validate(Path entry, State state) throws IOException {
        require(Files.isDirectory(entry, NOFOLLOW_LINKS) && Files.getOwner(entry).equals(Files.getOwner(store)));
        require(binding(state).equals(readReceipt(entry.resolve("receipt"))));
        try (var list = Files.list(entry)) { require(list.count() == 2); }
        Path data = entry.resolve("backup");
        verify(data, state.before());
        return data;
    }

    private void capacity(Path destination, long free) throws IOException {
        require(Math.min(free, Files.getFileStore(destination).getUsableSpace()) >= selected.bytes + 2 * 1024 * 1024);
    }

    // Invoked at PREPARED under the transaction lock, before the first live move.
    void checkpoint(boolean consent, long free, Signal fault) throws IOException {
        require(consent);
        checkpoint(target.read(), free, fault);
    }

    void resumeCheckpoint(State expected, boolean consent, long free, Signal fault) throws IOException {
        require(consent);
        try (var channel = target.lockChannel(); var lock = channel.lock()) {
            checkpoint(expected, free, fault);
        }
    }

    private void checkpoint(State state, long free, Signal fault) throws IOException {
        require(state.phase() == PENDING);
        String claim = binding(state);
        Path source = target.backup(state);
        Path entry = published(state);
        if (!Files.notExists(entry, NOFOLLOW_LINKS)) {
            validate(entry, state);
            return;
        }
        capacity(store, free);
        Path working = Files.createTempDirectory(store, ".copy-");
        copy(source, working.resolve("backup"), state.before());
        fault.hit(Point.COPIED);
        Path receipt = working.resolve("receipt");
        Files.write(receipt, claim.getBytes(UTF_8), CREATE_NEW, WRITE);
        Files.setPosixFilePermissions(receipt, PosixFilePermissions.fromString("rw-------"));
        try (var out = FileChannel.open(receipt, WRITE, NOFOLLOW_LINKS)) { out.force(true); }
        sync(working);
        validate(working, state);
        Files.move(working, entry, ATOMIC_MOVE);
        sync(store);
        fault.hit(Point.PUBLISHED);
        validate(entry, state);
    }

    // Never replace a damaged or unexpected local object. Only refill a missing directory.
    void repair(State expected, boolean consent, long free, Signal fault) throws IOException {
        require(consent);
        try (var channel = target.lockChannel(); var lock = channel.lock()) {
            Path source = validate(published(expected), expected);
            Path tx = target.root.resolve(expected.tx().toString());
            Path destination = tx.resolve("backup");
            if (!Files.notExists(destination, NOFOLLOW_LINKS)) {
                new RestoreProof.Snapshot(source, false).same(target.backup(expected));
                return;
            }
            capacity(tx, free);
            Path tmp = tx.resolve(".recover-" + UUID.randomUUID());
            copy(source, tmp, expected.before());
            fault.hit(Point.COPIED);
            validate(published(expected), expected);
            verify(tmp, expected.before());
            require(Files.notExists(destination, NOFOLLOW_LINKS));
            Files.move(tmp, destination, ATOMIC_MOVE);
            sync(tx);
            fault.hit(Point.REPAIRED);
            new RestoreProof.Snapshot(source, false).same(target.backup(expected));
        }
    }
}
