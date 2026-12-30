// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.id4.studio.modules.ProjectionModule.Archive;
import org.id4.studio.modules.ProjectionModule.Target;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class PackageVaultTest {
    private static final byte[] ABC = {'a', 'b', 'c'};
    private static final byte[] DEF = {'d', 'e', 'f'};
    private static final Archive FIRST = new Archive("synthetic-v1.zip", 3,
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    private static final Archive SECOND = new Archive("synthetic-v2.zip", 3,
            "cb8379ac2098aa165029e3938a51da0bcecfc008fd6795f401178647f96c5b34");

    @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();
    private Path root;
    private Path classicDirectory;
    private PackageVault vault;

    @Before
    public void setup() throws IOException {
        root = temporaryFolder.getRoot().getCanonicalFile().toPath().resolve("packages");
        classicDirectory = root.resolve(Target.NBT_CLASSIC.name());
        vault = newVault(Target.NBT_CLASSIC);
    }

    @Test
    public void restoresVerifiedBackupAcrossVaultInstancesAfterRemovingLocalCopy() throws IOException {
        assertFalse(vault.contains(FIRST));
        assertFalse(vault.hasBackup(FIRST));
        assertThrows(IOException.class, () -> vault.verifiedFile(FIRST));
        vault.store(FIRST, stream(ABC));
        assertArrayEquals(ABC, Files.readAllBytes(vault.verifiedFile(FIRST).toPath()));
        vault.backup(FIRST);
        vault.removeLocalCopy();
        vault.removeLocalCopy();

        PackageVault reopened = newVault(Target.NBT_CLASSIC);
        assertFalse(reopened.contains(FIRST));
        assertTrue(reopened.hasBackup(FIRST));
        reopened.restore(FIRST);
        assertTrue(reopened.contains(FIRST));
        assertTrue(reopened.hasBackup(FIRST));
        assertArrayEquals(ABC, Files.readAllBytes(reopened.verifiedFile(FIRST).toPath()));
    }

    @Test
    public void rejectsWrongLengthAndDigestAndKeepsBothCopies() throws IOException {
        vault.store(FIRST, stream(ABC));
        vault.backup(FIRST);
        for (byte[] invalid : List.of(new byte[] {'a', 'b'}, DEF, new byte[] {'a', 'b', 'c', 'd'})) {
            assertThrows(IOException.class, () -> vault.store(FIRST, stream(invalid)));
            assertTrue(vault.contains(FIRST));
            assertTrue(vault.hasBackup(FIRST));
        }
        assertThrows(IOException.class, () -> vault.backup(SECOND));
        assertThrows(IOException.class, () -> vault.restore(SECOND));
        assertThrows(IOException.class, () -> vault.verifiedFile(SECOND));
        assertTrue(vault.contains(FIRST));
        assertTrue(vault.hasBackup(FIRST));
        assertFiles("archive.bin", "backup.bin");
    }

    @Test
    public void detectsCorruptBackupAndRepairsCorruptLocalCopyFromIntactBackup() throws IOException {
        vault.store(FIRST, stream(ABC));
        vault.backup(FIRST);
        Files.write(classicDirectory.resolve("backup.bin"), DEF);
        assertFalse(vault.hasBackup(FIRST));
        assertThrows(IOException.class, () -> vault.restore(FIRST));
        assertTrue(vault.contains(FIRST));
        vault.backup(FIRST);
        Files.write(classicDirectory.resolve("archive.bin"), DEF);
        assertFalse(vault.contains(FIRST));
        assertThrows(IOException.class, () -> vault.backup(FIRST));
        assertTrue(vault.hasBackup(FIRST));
        vault.restore(FIRST);
        assertTrue(vault.contains(FIRST));
    }

    @Test
    public void isolatesTargetsEvenWhenTheyHaveTheSameArchivePin() throws IOException {
        vault.store(FIRST, stream(ABC));
        vault.backup(FIRST);
        for (Target target : List.of(Target.EVO_ID4, Target.EVO_ID5, Target.EVO_ID6)) {
            PackageVault other = newVault(target);
            assertFalse(other.contains(FIRST));
            assertFalse(other.hasBackup(FIRST));
            assertThrows(IOException.class, () -> other.restore(FIRST));
            other.store(SECOND, stream(DEF));
            assertTrue(other.contains(SECOND));
            other.removeLocalCopy();
            assertTrue(vault.contains(FIRST));
            assertTrue(vault.hasBackup(FIRST));
        }
    }

    @Test
    public void discardsInterruptedImportAndLeavesTheCallerStreamOpen() throws IOException {
        vault.store(FIRST, stream(ABC));
        AtomicBoolean closed = new AtomicBoolean();
        InputStream interrupted = new InputStream() {
            private boolean firstRead = true;

            @Override
            public int read(byte[] block, int offset, int length) throws IOException {
                if (!firstRead) return read();
                firstRead = false;
                block[offset] = 'd';
                return 1;
            }

            @Override
            public int read() throws IOException {
                throw new IOException("Synthetic interruption");
            }

            @Override
            public void close() {
                closed.set(true);
            }
        };
        assertThrows(IOException.class, () -> vault.store(SECOND, interrupted));
        assertFalse(closed.get());
        assertTrue(newVault(Target.NBT_CLASSIC).contains(FIRST));
        assertFiles("archive.bin");
    }

    @Test
    public void replacesAnActiveCopyOnlyWithAnotherVerifiedArchive() throws IOException {
        vault.store(FIRST, stream(ABC));
        vault.backup(FIRST);
        vault.store(SECOND, stream(DEF));
        assertTrue(vault.contains(SECOND));
        assertTrue(vault.hasBackup(FIRST));
        vault.restore(FIRST);
        assertFalse(vault.contains(SECOND));
        assertTrue(vault.contains(FIRST));
    }

    @Test
    public void refusesAnUnexpectedDirectoryAtTheActivePath() throws IOException {
        vault.store(FIRST, stream(ABC));
        vault.backup(FIRST);
        vault.removeLocalCopy();
        Path unexpected = Files.createDirectory(classicDirectory.resolve("archive.bin"));
        assertThrows(IOException.class, () -> vault.contains(FIRST));
        assertThrows(IOException.class, () -> vault.restore(FIRST));
        assertThrows(IOException.class, () -> vault.removeLocalCopy());
        assertTrue(Files.isDirectory(unexpected));
        assertTrue(vault.hasBackup(FIRST));
    }

    @Test
    public void refusesSymbolicDirectoryAndFileWhenSupported() throws IOException {
        Path outside = temporaryFolder.newFolder("outside").toPath();
        Files.createDirectory(root);
        try {
            Files.createSymbolicLink(classicDirectory, outside);
        } catch (IOException | UnsupportedOperationException error) {
            Assume.assumeNoException("Symbolic link creation is unavailable", error);
        }
        assertThrows(IOException.class, () -> vault.store(FIRST, stream(ABC)));
        assertFalse(Files.exists(outside.resolve("archive.bin")));
        Files.delete(classicDirectory);
        Files.createDirectory(classicDirectory);
        Path outsideFile = Files.write(outside.resolve("sentinel"), ABC);
        Files.createSymbolicLink(classicDirectory.resolve("archive.bin"), outsideFile);
        assertThrows(IOException.class, () -> vault.contains(FIRST));
        assertThrows(IOException.class, () -> vault.removeLocalCopy());
        assertThrows(IOException.class, () -> vault.store(SECOND, stream(DEF)));
        assertArrayEquals(ABC, Files.readAllBytes(outsideFile));
    }

    private PackageVault newVault(Target target) {
        return new PackageVault(root.toFile(), target);
    }

    private static InputStream stream(byte[] bytes) {
        return new ByteArrayInputStream(bytes);
    }

    private void assertFiles(String... names) throws IOException {
        try (Stream<Path> files = Files.list(classicDirectory)) {
            assertEquals(List.of(names), files.map(Path::getFileName).map(Path::toString).sorted().toList());
        }
    }
}
