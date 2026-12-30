// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Objects;

/** Offline capabilities only. No target may supply a transport, credentials or a writer. */
public interface ProjectionModule {
    enum Target { NBT_CLASSIC, EVO_ID4, EVO_ID5, EVO_ID6 }
    enum Support { UNVERIFIED, DOCUMENTED, LOCAL_AUDIT, EMBEDDED_PREVIEW }

    Target target();
    Support androidAuto();
    Support carPlay();
    String credit();
    String reference();
    default Archive archive() { return null; }

    /** Digest of a single version. A match says nothing about installation or vehicle safety. */
    final class Archive {
        public final String filename;
        public final long size;
        public final String sha256;

        public Archive(String filename, long size, String sha256) {
            if (!Objects.requireNonNull(filename).matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,150}\\.zip")
                    || size <= 0 || size > 128L * 1024 * 1024
                    || !Objects.requireNonNull(sha256).matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Invalid package metadata");
            }
            this.filename = filename;
            this.size = size;
            this.sha256 = sha256;
        }

        /** Reads at most the declared length plus one byte. The caller owns the stream. */
        public boolean matches(InputStream source) throws IOException {
            MessageDigest digest;
            try { digest = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException ex) { throw new AssertionError(ex); }
            byte[] block = new byte[32768];
            long remaining = size;
            while (remaining > 0) {
                int count = source.read(block, 0, (int) Math.min(remaining, block.length));
                if (count < 1) return false;
                digest.update(block, 0, count);
                remaining -= count;
            }
            if (source.read() != -1) return false;
            StringBuilder result = new StringBuilder(64);
            for (byte b : digest.digest()) result.append(String.format(Locale.ROOT, "%02x", b & 255));
            return sha256.contentEquals(result);
        }
    }
}
