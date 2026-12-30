// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import org.id4.studio.modules.ProjectionModule.Archive;
import org.junit.Test;

public final class ArchiveTest {
    private static final String ABC_SHA256 =
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private final Archive archive = new Archive("synthetic.zip", 3, ABC_SHA256);

    @Test
    public void acceptsTheExactDigestAcrossShortReadsAndLeavesTheStreamOpen() throws IOException {
        AtomicBoolean closed = new AtomicBoolean();
        InputStream source = new ByteArrayInputStream(new byte[] {'a', 'b', 'c'}) {
            @Override
            public int read(byte[] buffer, int offset, int length) {
                return super.read(buffer, offset, Math.min(1, length));
            }

            @Override
            public void close() {
                closed.set(true);
            }
        };

        assertTrue(archive.matches(source));
        assertFalse(closed.get());
    }

    @Test
    public void rejectsTruncatedAndCorruptedInput() throws IOException {
        assertFalse(archive.matches(new ByteArrayInputStream(new byte[] {'a', 'b'})));
        assertFalse(archive.matches(new ByteArrayInputStream(new byte[] {'a', 'b', 'd'})));
    }

    @Test
    public void rejectsExtraInputAfterConsumingOnlyOneAdditionalByte() throws IOException {
        ByteArrayInputStream source = new ByteArrayInputStream(
                new byte[] {'a', 'b', 'c', 'd', 'e', 'f'});

        assertFalse(archive.matches(source));
        assertEquals('e', source.read());
    }

    @Test
    public void propagatesReadFailure() {
        InputStream source = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("Synthetic read failure");
            }
        };

        assertThrows(IOException.class, () -> archive.matches(source));
    }

    @Test
    public void validatesFilenameSizeAndDigestMetadata() {
        long maximumSize = 128L * 1024 * 1024;
        assertEquals(maximumSize, new Archive("synthetic.zip", maximumSize, ABC_SHA256).size);

        assertThrows(IllegalArgumentException.class, () -> new Archive("../synthetic.zip", 3, ABC_SHA256));
        assertThrows(IllegalArgumentException.class, () -> new Archive("synthetic.txt", 3, ABC_SHA256));
        assertThrows(IllegalArgumentException.class, () -> new Archive("synthetic.zip", 0, ABC_SHA256));
        assertThrows(IllegalArgumentException.class,
                () -> new Archive("synthetic.zip", maximumSize + 1, ABC_SHA256));
        assertThrows(IllegalArgumentException.class,
                () -> new Archive("synthetic.zip", 3, ABC_SHA256.substring(1)));
        assertThrows(IllegalArgumentException.class,
                () -> new Archive("synthetic.zip", 3, "g" + ABC_SHA256.substring(1)));
    }
}
