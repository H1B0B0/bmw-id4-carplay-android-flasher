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
        for (String app : APPS)
            require(files.containsKey(app + "/.installed-by-nbt-aad") &&
                files.containsKey(app + "/" + app + ".manifest"));
    }
}
