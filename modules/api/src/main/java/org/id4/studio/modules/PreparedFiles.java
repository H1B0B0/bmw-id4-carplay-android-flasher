// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.id4.studio.modules.ComponentTrial.Entry;
import org.id4.studio.modules.ProjectionModule.Archive;
import org.id4.studio.modules.ProjectionModule.Target;

/** Materializes a profile's application files only in private Android storage. No executable modes. */
public final class PreparedFiles {
    private static final long LIMIT = 64L * 1024 * 1024;
    private static final String RECEIPT = ".prepared-v1";
    private static final LinkOption NO_LINK = LinkOption.NOFOLLOW_LINKS;
    // Rotation may create a second Activity before its predecessor's worker exits.
    private static final Object LOCK = new Object();
    private final Path directory, current, pending;
    private final Target target;

    public static final class Item {
        public final Entry source;
        public final String relative;

        public Item(Entry source, String relative) {
            this.source = source;
            this.relative = relative;
        }
    }

    public static final class Report {
        public final int files;
        public final long bytes;
        public final String sha256;

        private Report(int files, long bytes, String sha256) {
            this.files = files;
            this.bytes = bytes;
            this.sha256 = sha256;
        }
    }

    /** Root is the canonical no-backup directory provided by the app. */
    public PreparedFiles(File root, Target target) {
        this.target = Objects.requireNonNull(target);
        Path path = root.toPath();
        if (!path.isAbsolute() || path.getParent() == null || !path.equals(path.normalize())) {
            throw new IllegalArgumentException("Expected private root");
        }
        directory = path.resolve("prepared-" + target.name());
        current = directory.resolve("current");
        pending = directory.resolve("pending");
    }

    private static final class Layout {
        final List<Item> items;
        final Set<String> directories = new HashSet<>();
        final Set<String> files = new HashSet<>();
        long bytes;

        Layout(List<Item> plan) throws IOException {
            require(plan != null && !plan.isEmpty() && plan.size() <= 128);
            items = new ArrayList<>(plan);
            Set<String> sources = new HashSet<>();
            Map<String, String> spelling = new HashMap<>();
            int machine = 0;
            files.add(RECEIPT);
            for (Item item : items) {
                require(item != null && item.source != null);
                Entry entry = item.source;
                checkName(entry.name);
                checkName(item.relative);
                require(sources.add(entry.name.toLowerCase(Locale.ROOT)));
                require(entry.size > 0 && entry.size <= LIMIT - bytes
                        && entry.sha256 != null && entry.sha256.matches("[0-9a-f]{64}"));
                bytes += entry.size;
                if (entry.machine != 0) {
                    require((entry.machine == 3 || entry.machine == 40)
                            && (machine == 0 || machine == entry.machine));
                    machine = entry.machine;
                }
                String prefix = "";
                for (String segment : item.relative.split("/")) {
                    prefix = prefix.isEmpty() ? segment : prefix + "/" + segment;
                    String previous = spelling.putIfAbsent(prefix.toLowerCase(Locale.ROOT), prefix);
                    require(previous == null || previous.equals(prefix));
                    if (prefix.equals(item.relative)) {
                        require(!directories.contains(prefix) && files.add(prefix));
                    } else {
                        require(!files.contains(prefix));
                        directories.add(prefix);
                    }
                }
            }
            require(machine != 0);
        }

        private static void checkName(String name) throws IOException {
            require(name != null && name.length() <= 255 && name.matches("[A-Za-z0-9_+./-]+"));
            String[] parts = name.split("/", -1);
            require(parts.length <= 12);
            for (String segment : parts) {
                require(!segment.isEmpty() && !segment.endsWith(".") && !segment.startsWith(".")
                        && !segment.matches("(?i)(?:con|nul|aux|prn|com[1-9]|lpt[1-9])(?:\\..*)?"));
            }
        }

        Report report(Target target, Archive pin) {
            MessageDigest digest = ComponentTrial.digest();
            String header = "NBT-LOCAL-1\n" + target.name() + "\n" + pin.filename + "\n"
                    + pin.size + "\n" + pin.sha256 + "\n";
            digest.update(header.getBytes(StandardCharsets.US_ASCII));
            for (Item item : items) {
                Entry e = item.source;
                String line = item.relative + "\t" + e.name + "\t" + e.size + "\t"
                        + e.machine + "\t" + e.sha256 + "\n";
                digest.update(line.getBytes(StandardCharsets.US_ASCII));
            }
            return new Report(items.size(), bytes, ComponentTrial.hex(digest.digest()));
        }
    }

    /** Reads the tree again, detecting extra files, changed bytes, links and plan changes. */
    public Report inspect(Archive pin, List<Item> plan) throws IOException {
        synchronized (LOCK) {
            Layout layout = new Layout(plan);
            if (!openDirectory(false)) return null;
            clearPending(layout);
            if (Files.notExists(current, NO_LINK)) return null;
            return verify(current, layout, pin);
        }
    }

    /** Publish only an entirely read-back tree. An existing mismatched tree is never replaced. */
    public Report prepare(File archive, Archive pin, List<Item> plan) throws IOException {
        synchronized (LOCK) {
            Layout layout = new Layout(plan);
            require(Files.isRegularFile(archive.toPath(), NO_LINK));
            try (InputStream input = Files.newInputStream(archive.toPath(), NO_LINK)) {
                require(pin.matches(input));
            }
            openDirectory(true);
            clearPending(layout);
            if (!Files.notExists(current, NO_LINK)) return verify(current, layout, pin);
            require(directory.toFile().getUsableSpace() >= layout.bytes + 2L * 1024 * 1024);
            Files.createDirectory(pending);
            try {
                try (ZipFile zip = new ZipFile(archive)) {
                    Set<String> unique = new HashSet<>();
                    require(zip.size() <= 1024);
                    java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
                    while (entries.hasMoreElements()) {
                        require(unique.add(entries.nextElement().getName().toLowerCase(Locale.ROOT)));
                    }
                    for (Item item : layout.items) writeItem(zip, item);
                }
                byte[] receipt = layout.report(target, pin).sha256.getBytes(StandardCharsets.US_ASCII);
                try (FileChannel out = create(pending.resolve(RECEIPT))) {
                    Channels.newOutputStream(out).write(receipt);
                    out.force(true);
                }
                Report ready = verify(pending, layout, pin);
                Files.move(pending, current, StandardCopyOption.ATOMIC_MOVE);
                return ready;
            } finally {
                clearPending(layout);
            }
        }
    }

    /** Explicit removal is limited to this profile's known relative names. */
    public void discard(List<Item> plan) throws IOException {
        synchronized (LOCK) {
            Layout layout = new Layout(plan);
            if (!openDirectory(false)) return;
            clearPending(layout);
            if (Files.notExists(current, NO_LINK)) return;
            tree(current, layout);
            Files.move(current, pending, StandardCopyOption.ATOMIC_MOVE);
            clearPending(layout);
        }
    }

    private boolean openDirectory(boolean create) throws IOException {
        Path root = directory.getParent();
        require(Files.isDirectory(root, NO_LINK) && root.equals(root.toFile().getCanonicalFile().toPath()));
        if (Files.notExists(directory, NO_LINK)) {
            if (!create) return false;
            Files.createDirectory(directory);
        }
        require(Files.isDirectory(directory, NO_LINK));
        return true;
    }

    private static FileChannel create(Path path) throws IOException {
        return FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, NO_LINK);
    }

    private void writeItem(ZipFile zip, Item item) throws IOException {
        Entry entry = item.source;
        ZipEntry source = zip.getEntry(entry.name);
        require(source != null && !source.isDirectory() && source.getSize() == entry.size);
        Path file = pending.resolve(item.relative);
        Path folder = pending;
        for (Path segment : pending.relativize(file.getParent())) {
            folder = folder.resolve(segment);
            if (Files.notExists(folder, NO_LINK)) Files.createDirectory(folder);
            require(Files.isDirectory(folder, NO_LINK));
        }
        try (InputStream input = zip.getInputStream(source);
             FileChannel channel = create(file);
             OutputStream out = new BufferedOutputStream(Channels.newOutputStream(channel))) {
            ComponentTrial.checkItem(input, entry, null, out);
            require(input.read() == -1);
            out.flush();
            channel.force(true);
        }
    }

    private Report verify(Path base, Layout layout, Archive pin) throws IOException {
        Report result = layout.report(target, pin);
        List<Path> paths = tree(base, layout);
        require(paths.size() == layout.files.size() + layout.directories.size());
        try (InputStream input = Files.newInputStream(base.resolve(RECEIPT), NO_LINK)) {
            for (byte b : result.sha256.getBytes(StandardCharsets.US_ASCII)) require(input.read() == b);
            require(input.read() == -1);
        }
        for (Item item : layout.items) {
            Path file = base.resolve(item.relative);
            require(Files.size(file) == item.source.size);
            try (InputStream input = new BufferedInputStream(Files.newInputStream(file, NO_LINK))) {
                ComponentTrial.checkItem(input, item.source, null, null);
                require(input.read() == -1);
            }
        }
        return result;
    }

    // Only descend into recognized directories. Validate every name before the first deletion.
    private static List<Path> tree(Path base, Layout layout) throws IOException {
        require(Files.isDirectory(base, NO_LINK));
        List<Path> paths = new ArrayList<>();
        visit(base, "", layout, paths);
        return paths;
    }

    private static void visit(Path path, String prefix, Layout layout, List<Path> paths) throws IOException {
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(path)) {
            for (Path entry : entries) {
                String name = prefix + entry.getFileName().toString();
                if (layout.directories.contains(name)) {
                    require(Files.isDirectory(entry, NO_LINK));
                    visit(entry, name + "/", layout, paths);
                } else {
                    require(layout.files.contains(name) && Files.isRegularFile(entry, NO_LINK));
                }
                paths.add(entry);
            }
        }
    }

    private void clearPending(Layout layout) throws IOException {
        if (Files.notExists(pending, NO_LINK)) return;
        for (Path path : tree(pending, layout)) Files.delete(path);
        Files.delete(pending);
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Cannot verify prepared application files");
    }
}
