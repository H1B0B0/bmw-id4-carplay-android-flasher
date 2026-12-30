package org.id4.studio;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.*;
import static java.nio.file.StandardOpenOption.*;
import static org.id4.studio.Payload.*;

/** Local transaction lab, deliberately outside the APK. Linux disk or a Unix fixture in RAM.
 * Only two supported baseline states: absent or pristine pinned selection.
 */
final class DiskLab {
    enum Op { INSTALL, REMOVE, RESTORE }
    enum Phase { READY, PENDING, COMMITTED, REVERTED }
    enum Step { BACKUP, STAGED, PREPARED, FIRST, SECOND, MANIFEST, SWITCHED, ACK }
    interface Rename { void perform(Path from, Path to) throws IOException; }
    private final Rename rename;
    interface Hook { void hit(Step s) throws IOException; }
    static final Hook NORMAL = s -> {};
    record State(int seq, Op op, boolean before, UUID tx, Phase phase) {
        State finish(Phase p) { return new State(seq, op, before, tx, p); }
        boolean current() { return phase == Phase.COMMITTED ? !before : before; }
    }

    final Path root, live;
    private final Payload pkg;
    private final UserPrincipal owner;
    private final GroupPrincipal group;
    private final UUID unit;
    private static final String DIR = "drwxr-xr-x", PRIVATE = "rw-------";

    static DiskLab create(Path parent, Payload pkg) throws IOException {
        Path root = Files.createTempDirectory(parent, "id4-lab-");
        UUID id = UUID.randomUUID();
        write(root.resolve("unit"), id.toString().getBytes(UTF_8), PRIVATE);
        mkdir(root.resolve("Plugins"));
        write(root.resolve("lock"), new byte[0], PRIVATE);
        DiskLab lab = new DiskLab(root, pkg, id);
        lab.save(new State(0, Op.INSTALL, false, UUID.randomUUID(), Phase.READY));
        return lab;
    }

    DiskLab(Path root, Payload pkg, UUID expected) throws IOException {
        this(root,pkg,expected,(from,to) -> Files.move(from,to,ATOMIC_MOVE));
    }

    DiskLab(Path root, Payload pkg, UUID expected, Rename rename) throws IOException {
        this.rename = Objects.requireNonNull(rename);
        this.root = root;
        this.pkg = pkg;
        live = root.resolve("Plugins");
        unit = expected;
        var a = Files.readAttributes(root, PosixFileAttributes.class, NOFOLLOW_LINKS);
        require(a.isDirectory() && root.getFileName().toString().startsWith("id4-lab-") &&
            PosixFilePermissions.toString(a.permissions()).equals("rwx------"));
        owner = a.owner();
        group = a.group();
        check(root.resolve("unit"), PRIVATE);
        require(FixtureText.read(root.resolve("unit")).equals(unit.toString()));
        check(live, DIR);
        check(root.resolve("lock"), PRIVATE);
    }

    UUID unit() { return unit; }

    static void sync(Path dir) throws IOException {
        // The JVM-only Jimfs fixture has no physical directory or durability guarantee.
        // Never swallow a native file system's fsync failure.
        if ("jimfs".equals(dir.getFileSystem().provider().getScheme())) {
            require(Files.isDirectory(dir, NOFOLLOW_LINKS));
            return;
        }
        try (var channel = FileChannel.open(dir, READ, NOFOLLOW_LINKS)) { channel.force(true); }
    }

    private static void mkdir(Path dir) throws IOException {
        Files.createDirectory(dir);
        Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString(DIR.substring(1)));
        sync(dir);
        sync(dir.getParent());
    }

    private static void write(Path path, byte[] bytes, String mode) throws IOException {
        Files.write(path, bytes, CREATE_NEW, WRITE);
        Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(mode));
        try (var channel = FileChannel.open(path, WRITE, NOFOLLOW_LINKS)) { channel.force(true); }
        sync(path.getParent());
    }

    private void check(Path p, String mode) throws IOException {
        var a = Files.readAttributes(p, PosixFileAttributes.class, NOFOLLOW_LINKS);
        require(a.owner().equals(owner) && a.group().equals(group) &&
            PosixFilePermissions.toString(a.permissions()).equals(mode.equals(DIR) ? mode.substring(1) : mode) &&
            ((int)Files.getAttribute(p, "unix:mode", NOFOLLOW_LINKS) & 07000) == 0);
        if (mode.equals(DIR)) require(a.isDirectory());
        else require(a.isRegularFile() && (int)Files.getAttribute(p, "unix:nlink", NOFOLLOW_LINKS) == 1);
    }

    private void move(Path from, Path to) throws IOException {
        require(Files.notExists(to, NOFOLLOW_LINKS));
        rename.perform(from,to);
        require(Files.notExists(from, NOFOLLOW_LINKS) && Files.exists(to, NOFOLLOW_LINKS));
        sync(from.getParent());
        sync(to.getParent());
    }

    private String seal(String data) throws IOException {
        return data + " " + sha((unit + ":" + pkg.identity + ":" + data).getBytes(UTF_8));
    }

    private void save(State s) throws IOException {
        String body = s.seq + " " + s.op + " " + s.before + " " + s.tx + " " + s.phase;
        Path tmp = root.resolve("state-" + UUID.randomUUID());
        write(tmp, seal(body).getBytes(UTF_8), PRIVATE);
        Files.move(tmp, root.resolve("state"), ATOMIC_MOVE, REPLACE_EXISTING);
        sync(root);
    }

    State read() throws IOException {
        check(root.resolve("state"), PRIVATE);
        String data = FixtureText.read(root.resolve("state"));
        String[] fields = data.split(" ");
        require(fields.length == 6 && data.equals(seal(data.substring(0, data.lastIndexOf(' ')))));
        try {
            return new State(Integer.parseInt(fields[0]), Op.valueOf(fields[1]),
                Boolean.parseBoolean(fields[2]), UUID.fromString(fields[3]), Phase.valueOf(fields[4]));
        } catch (IllegalArgumentException e) { throw new IOException(e); }
    }

    // A dark folder contains every file except its menu manifest.
    private enum Shape { ABSENT, DARK, FULL }
    private Shape shape(Path base, String app) throws IOException {
        Path dir = base.resolve(app);
        if (Files.notExists(dir, NOFOLLOW_LINKS)) return Shape.ABSENT;
        require(pkg.apps.contains(app));
        check(dir, DIR);
        Set<String> expected = new HashSet<>();
        for (String name : pkg.files.keySet()) if (name.startsWith(app + "/")) expected.add(name);
        if (pkg.wifi && app.equals("NbtAad4")) expected.add(app + "/wifi");
        try (var walk = Files.walk(dir)) {
            for (Path p : (Iterable<Path>)walk::iterator) {
                if (p.equals(dir)) continue;
                String name = base.relativize(p).toString();
                require(expected.remove(name));
                if (name.equals("NbtAad4/wifi")) check(p, DIR);
                else {
                    check(p, mode(name));
                    try (var input = Files.newInputStream(p, NOFOLLOW_LINKS)) {
                        require(pkg.hashes.get(name).equals(Catalog.hash(input)));
                    }
                }
            }
        }
        if (expected.isEmpty()) return Shape.FULL;
        require(expected.equals(Set.of(app + "/" + app + ".manifest")));
        return Shape.DARK;
    }

    void verify(Path base, boolean installed) throws IOException {
        pkg.checkSelection();
        check(base, DIR);
        for (String app : APPS)
            require(shape(base, app) == (installed && pkg.apps.contains(app) ? Shape.FULL : Shape.ABSENT));
    }

    private void snapshot(Path source, Path dest, boolean full) throws IOException {
        mkdir(dest);
        if (full) {
            for (String app : pkg.apps) mkdir(dest.resolve(app));
            if (pkg.wifi) mkdir(dest.resolve("NbtAad4/wifi"));
            for (var file : pkg.files.entrySet()) {
                String name = file.getKey();
                byte[] bytes = source == null ? file.getValue() : Files.readAllBytes(source.resolve(name));
                write(dest.resolve(name), bytes, mode(name));
            }
        }
        verify(dest, full);
    }

    String checkedReceipt(State s) throws IOException {
        Path tx = root.resolve(s.tx.toString());
        check(tx, DIR);
        check(tx.resolve("receipt"), PRIVATE);
        String expected = seal(s.tx + " " + s.before);
        require(Files.size(tx.resolve("receipt")) == expected.getBytes(UTF_8).length);
        require(FixtureText.read(tx.resolve("receipt")).equals(expected));
        return expected;
    }

    Path backup(State s) throws IOException {
        checkedReceipt(s);
        Path backup = root.resolve(s.tx.toString()).resolve("backup");
        verify(backup, s.before);
        return backup;
    }

    private void converge(boolean full, Path work, Hook hook) throws IOException {
        // Validate both sides before touching either. Restart from observed disk state.
        for (String app : APPS) shape(live, app);
        if (full) verify(work, true);
        for (String app : pkg.apps) {
            Path marker = root.getFileSystem().getPath(app, app + ".manifest");
            if (full) move(work.resolve(marker), work.resolve(app + ".manifest"));
            else if (shape(live, app) == Shape.FULL)
                move(live.resolve(marker), work.resolve(app + ".manifest"));
        }
        for (String app : pkg.apps) {
            Shape observed = shape(live, app);
            if (full && observed == Shape.ABSENT) move(work.resolve(app), live.resolve(app));
            if (!full && observed == Shape.DARK) move(live.resolve(app), work.resolve(app));
            hook.hit(app.equals(APPS.get(0)) ? Step.FIRST : Step.SECOND);
        }
        if (full) for (String app : pkg.apps) {
            if (shape(live, app) == Shape.DARK)
                move(work.resolve(app + ".manifest"), live.resolve(app).resolve(app + ".manifest"));
            hook.hit(Step.MANIFEST);
        }
        verify(live, full);
        hook.hit(Step.SWITCHED);
    }

    FileChannel lockChannel() throws IOException {
        check(root.resolve("lock"), PRIVATE);
        check(live, DIR);
        return FileChannel.open(root.resolve("lock"), WRITE, NOFOLLOW_LINKS);
    }

    State apply(int seq, Op op, boolean consent, long available, Hook hook) throws IOException {
        require(consent);
        pkg.checkSelection();
        try (var ch = lockChannel(); var lock = ch.lock()) {
            State last = read();
            require(last.phase != Phase.PENDING);
            boolean before = last.current();
            verify(live, before);
            if (seq == last.seq && seq > 0 && op == last.op) return last;
            require(seq == last.seq + 1);
            Path source = null;
            if (op == Op.RESTORE) {
                require(last.phase == Phase.COMMITTED && last.before != before);
                source = backup(last);
            } else require(op == (before ? Op.REMOVE : Op.INSTALL));
            require(Math.min(available, Files.getFileStore(root).getUsableSpace()) >=
                3 * pkg.bytes + 2 * 1024 * 1024);
            State next = new State(seq, op, before, UUID.randomUUID(), Phase.PENDING);
            Path tx = root.resolve(next.tx.toString());
            mkdir(tx);
            snapshot(live, tx.resolve("backup"), before);
            write(tx.resolve("receipt"), seal(next.tx + " " + before).getBytes(UTF_8), PRIVATE);
            hook.hit(Step.BACKUP);
            backup(next);
            Path staged = tx.resolve("stage");
            snapshot(source, staged, !before);
            hook.hit(Step.STAGED);
            verify(staged, !before);
            verify(live, before);
            save(next);
            hook.hit(Step.PREPARED);
            converge(!before, staged, hook);
            State done = next.finish(Phase.COMMITTED);
            save(done);
            hook.hit(Step.ACK);
            return done;
        }
    }

    State reconnect(boolean consent, Hook hook) throws IOException {
        require(consent);
        pkg.checkSelection();
        try (var ch = lockChannel(); var lock = ch.lock()) {
            State s = read();
            if (s.phase != Phase.PENDING) {
                verify(live, s.current());
                return s;
            }
            Path source = backup(s);
            // Reject unknown live data before creating a rollback workspace.
            for (String app : APPS) shape(live, app);
            // A fresh workspace makes interrupted rollback itself restartable.
            Path work = root.resolve("undo-" + UUID.randomUUID());
            snapshot(source, work, s.before);
            converge(s.before, work, hook);
            State restored = s.finish(Phase.REVERTED);
            save(restored);
            return restored;
        }
    }
}
