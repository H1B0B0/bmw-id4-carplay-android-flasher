package org.id4.studio;

import java.io.*;
import java.security.*;
import java.util.*;

public enum Catalog {
    AACP("NBT-Evo-ID4-1.7.2-beta-manual.zip",
         "48e5e56c31e22937bc0c421a8cbdf399b0e7732d78e187a47f5b5f64e947fdf5");

    public final String filename, digest;

    Catalog(String filename, String digest) {
        this.filename = filename;
        this.digest = digest;
    }

    public boolean matches(InputStream source) throws IOException {
        return digest.equals(hash(source));
    }

    static String hash(InputStream source) throws IOException {
        MessageDigest sha;
        try { sha = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
        byte[] buffer = new byte[32768];
        long size = 0;
        for (int n; (n = source.read(buffer)) != -1;) {
            size += n;
            if (size > 128L * 1024 * 1024 || n == 0) throw new IOException();
            sha.update(buffer, 0, n);
        }
        StringBuilder out = new StringBuilder();
        for (byte b : sha.digest()) out.append(String.format(Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }
}
