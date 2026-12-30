// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Checks the published slots manifest from a stable, private copy of the pinned ZIP. */
public final class ClassicManifest {
    private static final String MANIFEST = "payload/manifest.json";
    private static final int MAX_MANIFEST_BYTES = 64 * 1024;
    private static final long MAX_ENTRY_BYTES = 16L * 1024 * 1024;
    private static final Pattern CREDENTIAL_NAME = Pattern.compile(
            "(?:^|[/._-])(?:key|cert|certificate|ca|passwd|password|credential|secret|ssh|"
            + "authorized_keys|private|token)(?:$|[/._-])|"
            + "\\.(?:pem|key|crt|cer|pfx|p12|jks|keystore|der)$", Pattern.CASE_INSENSITIVE);
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private ClassicManifest() {}

    public static final class Report {
        /** Number of entries hashed individually. Key and certificate entries are excluded. */
        public final int verifiedFiles;
        public final long verifiedBytes;

        private Report(int verifiedFiles, long verifiedBytes) {
            this.verifiedFiles = verifiedFiles;
            this.verifiedBytes = verifiedBytes;
        }
    }

    public static Report inspect(File archive) throws IOException {
        return inspect(archive, new NbtClassicModule().archive());
    }

    static Report inspect(File archive, ProjectionModule.Archive pin) throws IOException {
        return inspect(archive, pin, null);
    }

    static Report inspect(File archive, ProjectionModule.Archive pin, RowFilter filter)
            throws IOException {
        ClassicInventory.Report inventory = ClassicInventory.inspect(archive, pin);
        String root = pin.filename.substring(0, pin.filename.length() - 4);
        String prefix = "NBT-AndroidAuto-Installer-";
        String suffix = "-python";
        if (!root.startsWith(prefix) || !root.endsWith(suffix)
                || root.length() <= prefix.length() + suffix.length()) throw invalid();
        String version = root.substring(prefix.length(), root.length() - suffix.length()) + "+CLEAN";
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry manifest = requiredFile(zip, root + "/" + MANIFEST);
            long length = manifest.getSize();
            if (length <= 0 || length > MAX_MANIFEST_BYTES) throw invalid();
            byte[] bytes = new byte[(int) length];
            try (InputStream input = zip.getInputStream(manifest)) {
                for (int offset = 0; offset < bytes.length;) {
                    int count = input.read(bytes, offset, bytes.length - offset);
                    if (count <= 0) throw invalid();
                    offset += count;
                }
                if (input.read() != -1) throw invalid();
            }
            List<Row> rows = readManifest(new String(bytes, StandardCharsets.UTF_8), version);
            if (rows.size() != inventory.payloadFiles - 1) throw invalid();
            return verifyEntries(zip, root + "/payload/", rows, filter);
        } catch (IOException | IllegalArgumentException e) {
            // Errors exposed to the UI never include entry names or manifest field values.
            throw invalid();
        }
    }

    private static Report verifyEntries(ZipFile zip, String payload, List<Row> rows,
            RowFilter filter) throws IOException {
        Set<String> sources = new HashSet<>();
        Set<String> targets = new HashSet<>();
        int verifiedFiles = 0;
        long verifiedBytes = 0;
        byte[] buffer = new byte[32 * 1024];
        MessageDigest sha256 = sha256();
        for (Row row : rows) {
            if (!sources.add(row.source.toLowerCase(Locale.ROOT))
                    || !targets.add(row.target.toLowerCase(Locale.ROOT))) throw invalid();
            ZipEntry entry = requiredFile(zip, payload + row.source);
            if (entry.getSize() != row.size) throw invalid();
            boolean included = filter == null || filter.include(zip, entry, row);
            if (!included || row.isCredential()) continue;
            sha256.reset();
            try (InputStream input = zip.getInputStream(entry)) {
                long remaining = row.size;
                while (remaining > 0) {
                    int count = input.read(buffer, 0, (int) Math.min(remaining, buffer.length));
                    if (count <= 0) throw invalid();
                    sha256.update(buffer, 0, count);
                    remaining -= count;
                }
                if (input.read() != -1) throw invalid();
            }
            if (!hex(sha256.digest()).equals(row.digest)) throw invalid();
            ++verifiedFiles;
            verifiedBytes += row.size;
        }
        if (verifiedFiles == 0) throw invalid();
        return new Report(verifiedFiles, verifiedBytes);
    }

    private static List<Row> readManifest(String contents, String version) throws IOException {
        Json input = new Json(contents);
        Map<String, String> header = new HashMap<>();
        List<Row> rows = new ArrayList<>();
        input.object(key -> {
            switch (key) {
                case "version":
                case "layout":
                    header.put(key, input.string());
                    break;
                case "files":
                    input.array(() -> {
                        if (rows.size() >= 255) throw invalid();
                        rows.add(readRow(input));
                    });
                    break;
                default: throw invalid();
            }
        });
        if (!input.finished() || !version.equals(header.get("version"))
                || !"slots".equals(header.get("layout")) || rows.isEmpty()) throw invalid();
        return rows;
    }

    private static Row readRow(Json input) throws IOException {
        Map<String, String> fields = new HashMap<>();
        input.object(key -> {
            switch (key) {
                case "source":
                case "target":
                case "mode":
                case "sha256":
                    fields.put(key, input.string());
                    break;
                case "size":
                    fields.put(key, input.number());
                    break;
                default: throw invalid();
            }
        });
        if (fields.size() != 5) throw invalid();
        String source = fields.get("source");
        String target = fields.get("target");
        String digest = fields.get("sha256");
        long size = Long.parseLong(fields.get("size"));
        if (!source.matches("(?:plugin|rt|slot|srm)/.+") || !safeRelativePath(source)
                || !validTarget(target) || !fields.get("mode").matches("[0-7]{3}")
                || !digest.matches("[0-9a-f]{64}") || size > MAX_ENTRY_BYTES) throw invalid();
        return new Row(source, target, size, digest);
    }

    private static boolean safeRelativePath(String path) {
        if (path.length() > 256 || !path.matches("[A-Za-z0-9._/-]+")) return false;
        for (String part : path.split("/", -1)) {
            if (part.isEmpty() || part.endsWith(".")) return false;
        }
        return true;
    }

    private static boolean validTarget(String path) {
        if (path.startsWith("{slot}/")) return safeRelativePath(path.substring(7));
        return path.startsWith("/") && safeRelativePath(path.substring(1));
    }

    private static ZipEntry requiredFile(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null || entry.isDirectory()) throw invalid();
        return entry;
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private static String hex(byte[] digest) {
        char[] result = new char[digest.length * 2];
        for (int i = 0; i < digest.length; i++) {
            result[2 * i] = HEX[(digest[i] & 255) >>> 4];
            result[2 * i + 1] = HEX[digest[i] & 15];
        }
        return new String(result);
    }

    private static IOException invalid() {
        return new IOException("Invalid Classic NBT payload manifest");
    }

    static final class Row {
        final String source;
        final String target;
        final long size;
        final String digest;

        Row(String source, String target, long size, String digest) {
            this.source = source;
            this.target = target;
            this.size = size;
            this.digest = digest;
        }

        boolean isCredential() {
            return CREDENTIAL_NAME.matcher(source).find() || CREDENTIAL_NAME.matcher(target).find();
        }
    }

    @FunctionalInterface
    interface RowFilter {
        boolean include(ZipFile zip, ZipEntry entry, Row row) throws IOException;
    }

    @FunctionalInterface
    private interface CheckedAction {
        void run() throws IOException;
    }

    @FunctionalInterface
    private interface Property {
        void read(String key) throws IOException;
    }

    /**
     * The pinned manifest uses ASCII paths and values, with plain strings and unsigned integers.
     * Reject alternate encodings and any structure outside this schema.
     */
    private static final class Json {
        private static final Pattern STRING = Pattern.compile("\"[A-Za-z0-9._+/{}-]*\"");
        private static final Pattern NUMBER = Pattern.compile("(?:0|[1-9][0-9]{0,8})");
        private final String text;
        private int offset;

        Json(String text) {
            this.text = text;
        }

        String string() throws IOException {
            String token = token(STRING);
            return token.substring(1, token.length() - 1);
        }

        String number() throws IOException {
            return token(NUMBER);
        }

        void object(Property property) throws IOException {
            Set<String> keys = new HashSet<>();
            list('{', '}', () -> {
                String key = string();
                if (!keys.add(key) || !take(':')) throw invalid();
                property.read(key);
            });
        }

        void array(CheckedAction element) throws IOException {
            list('[', ']', element);
        }

        boolean finished() {
            skipSpace();
            return offset == text.length();
        }

        private void list(char open, char close, CheckedAction action) throws IOException {
            if (!take(open)) throw invalid();
            if (take(close)) return;
            do {
                action.run();
            } while (take(','));
            if (!take(close)) throw invalid();
        }

        private String token(Pattern pattern) throws IOException {
            skipSpace();
            Matcher matcher = pattern.matcher(text).region(offset, text.length());
            if (!matcher.lookingAt()) throw invalid();
            offset = matcher.end();
            return matcher.group();
        }

        private boolean take(char delimiter) {
            skipSpace();
            if (offset >= text.length() || text.charAt(offset) != delimiter) return false;
            ++offset;
            return true;
        }

        private void skipSpace() {
            while (offset < text.length() && " \t\r\n".indexOf(text.charAt(offset)) >= 0) {
                ++offset;
            }
        }
    }
}
