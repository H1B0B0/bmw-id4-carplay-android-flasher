package org.id4.studio;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Linux lab only. Verified bytes are data and never loaded as code. */
final class Payload {
    static final List<String> APPS = List.of("NbtAad4", "NbtCarPlay4");
    static final String PREFIX = "NBT-Evo-ID4-1.7.2-beta-manual/";
    final Map<String,byte[]> files = new TreeMap<>();
    final Map<String,String> hashes = new TreeMap<>();
    final String identity;
    long bytes;

    private static final Set<String> AA = Set.of(
        "NbtAad4/.installed-by-nbt-aad", "NbtAad4/NbtAad4.manifest", "NbtAad4/NbtAad4.xml",
        "NbtAad4/NbtAad4_ALL_Images.zip", "NbtAad4/NbtAad4_ALL_Texts.zip", "NbtAad4/VERSION",
        "NbtAad4/aa.sh", "NbtAad4/libNbtAad4.so", "NbtAad4/nbt-aad-id4");
    private static final Set<String> ADD_CARPLAY = Set.of(
        "NbtAad4/nbt-carplay", "NbtCarPlay4/.installed-by-nbt-aad", "NbtCarPlay4/NbtCarPlay4.manifest",
        "NbtCarPlay4/NbtCarPlay4.xml", "NbtCarPlay4/NbtCarPlay4_ALL_Images.zip",
        "NbtCarPlay4/NbtCarPlay4_ALL_Texts.zip", "NbtCarPlay4/libNbtCarPlay4.so");
    private static final Set<String> WIFI = Set.of(
        "NbtAad4/nbt-wifi", "NbtAad4/wifi/wifi-firmware.pack");

    private final boolean originalFixture;
    final List<String> apps;
    final boolean wifi;

    /** Only full inert fixtures can be projected into one of the two catalog profiles. */
    Payload selection(Set<String> paths) throws IOException {
        require(originalFixture && paths != null);
        Set<String> choice = new HashSet<>(paths);
        Set<String> combined = new HashSet<>(AA);
        combined.addAll(ADD_CARPLAY);
        require(choice.equals(AA) || choice.equals(combined));
        return new Payload(this, choice);
    }

    private Payload(Payload original, Set<String> choice) throws IOException {
        originalFixture = false;
        wifi = false;
        apps = choice.equals(AA) ? List.of("NbtAad4") : APPS;
        for (String name : choice) {
            byte[] data = ("inert test data " + name).getBytes(UTF_8);
            require(Arrays.equals(original.files.get(name), data));
            files.put(name, data);
            hashes.put(name, sha(data));
            bytes += data.length;
        }
        // Sorted path list binds both journal and backup receipts to this exact selection.
        identity = original.identity + "-selection-" + sha(String.join("\n", files.keySet()).getBytes(UTF_8));
    }

    // Reject attempts to change the plan or substitute bytes after selection.
    void checkSelection() throws IOException {
        Set<String> paths = new HashSet<>(AA);
        if (apps.contains("NbtCarPlay4")) paths.addAll(ADD_CARPLAY);
        if (wifi) paths.addAll(WIFI);
        require(paths.equals(files.keySet()) && paths.equals(hashes.keySet()));
        if (!wifi) for (String name : paths) {
            byte[] data = ("inert test data " + name).getBytes(UTF_8);
            require(Arrays.equals(files.get(name), data) && sha(data).equals(hashes.get(name)));
        }
    }

    static void require(boolean ok) throws IOException {
        if (!ok) throw new IOException("Lab invariant failed");
    }

    static String sha(byte[] data) throws IOException {
        return Catalog.hash(new ByteArrayInputStream(data));
    }

    static String mode(String path) {
        return path.endsWith(".so") || path.endsWith(".sh") ||
            path.matches("NbtAad4/nbt-(aad-id4|wifi|carplay)") ? "rwxr-xr-x" : "rw-r--r--";
    }

    Payload(String archive) throws IOException {
        this(archive,Path.of("upstream/manual.sha256"));
    }

    Payload(String archive, Path inventory) throws IOException {
        boolean fixture = archive.equals("-");
        originalFixture = fixture;
        apps = APPS;
        wifi = true;
        var pins = Files.readAllLines(inventory);
        require(pins.size() == 26);
        identity = (fixture ? "fixture-" : Catalog.AACP.digest) +
            sha(String.join("\n", pins).getBytes(UTF_8));
        if (!fixture) Archive.main(new String[]{archive});
        try (ZipFile zip = fixture ? null : new ZipFile(archive)) {
            Set<String> paths = new HashSet<>();
            for (String line : pins) {
                String[] parts = line.split("  ", 2);
                require(parts[1].startsWith(PREFIX) && paths.add(parts[1]));
                String name = parts[1].substring(PREFIX.length());
                if (!APPS.contains(name.split("/")[0])) continue;
                require(name.matches("(NbtAad4|NbtCarPlay4)/(wifi/)?[.a-zA-Z0-9_-]+") &&
                        !name.endsWith("/.") && !name.endsWith("/.."));
                byte[] data;
                if (fixture) data = ("inert test data " + name).getBytes(UTF_8);
                else try (InputStream in = zip.getInputStream(zip.getEntry(parts[1]))) {
                    data = in.readNBytes(32000001);
                    require(data.length <= 32000000 && sha(data).equals(parts[0]));
                }
                files.put(name, data);
                hashes.put(name, sha(data));
                bytes += data.length;
            }
        }
        require(files.size() == 18);
        checkSelection();
        for (String app : APPS)
            require(files.containsKey(app + "/.installed-by-nbt-aad") &&
                files.containsKey(app + "/" + app + ".manifest"));
    }
}
