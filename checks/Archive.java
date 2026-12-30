package org.id4.studio;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** CI inventory only. Never extract, load or execute files from the input. */
public final class Archive {
    public static void main(String[] args) throws IOException {
        File file = new File(args[0]);
        try (InputStream input = new FileInputStream(file)) {
            if (!Catalog.AACP.matches(input)) throw new IOException("Unexpected upstream SHA-256");
        }
        Set<String> names = new HashSet<>();
        List<String> inventory = new ArrayList<>();
        long size = 0;
        try (ZipFile zip = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.startsWith("/") || name.contains("\\") || name.contains(":") ||
                    Arrays.asList(name.split("/")).contains("..") || !names.add(name) ||
                    entry.getSize() < 0 || entry.getSize() > 32000000 ||
                    (size += entry.getSize()) > 128000000) throw new IOException("Unsafe ZIP");
                if (!entry.isDirectory()) try (InputStream in = zip.getInputStream(entry)) {
                    inventory.add(Catalog.hash(in) + "  " + name);
                }
            }
        }
        if (!inventory.equals(java.nio.file.Files.readAllLines(java.nio.file.Path.of("upstream/manual.sha256"))))
            throw new IOException("Entry digest or path mismatch");
        if (names.isEmpty()) throw new IOException("Empty ZIP");
        System.out.println("Pinned archive verified. Entries including directories: " + names.size());
    }
}
