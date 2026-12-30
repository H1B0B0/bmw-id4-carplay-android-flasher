// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.id4.studio.modules.ComponentTrial.Entry;
import org.id4.studio.modules.ComponentTrial.Report;
import org.id4.studio.modules.ProjectionModule.Archive;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class ComponentTrialTest {
    private static final String NATIVE_NAME = "package/plugin/sample.so";
    private static final String DATA_NAME = "package/plugin/menu.xml";
    private static final byte[] DATA = {'t', 'e', 's', 't'};
    private static final byte[] WITNESS_DATA = {'k', 'e', 'e', 'p'};
    private static final int X86 = 3;
    private static final int ARM = 40;
    private static final String WRONG_DIGEST = "0".repeat(64);

    @Rule public final TemporaryFolder temporaryFolder = TemporaryFolder.builder().assureDeletion().build();

    private File cache;
    private File witness;

    @Before
    public void prepareCache() throws IOException {
        cache = temporaryFolder.newFolder("cache");
        witness = new File(cache, "existing.txt");
        Files.write(witness.toPath(), WITNESS_DATA);
    }

    @Test
    public void readsBackVerifiedComponentsAndPreservesExistingCacheFiles() throws IOException {
        for (int machine : new int[] {X86, ARM}) {
            Part component = new Part(NATIVE_NAME, elf32(machine));
            Part data = new Part(DATA_NAME, DATA);
            Fixture fixture = archive(component, data);
            List<Entry> plan = List.of(component.entry(machine), data.entry(0));
            byte[] original = Files.readAllBytes(fixture.file.toPath());

            Report report = ComponentTrial.run(cache, fixture.file, fixture.pin, plan);

            assertEquals(2, report.files);
            assertEquals(52L + DATA.length, report.bytes);
            assertEquals(1, report.nativeFiles);
            assertEquals(machine, report.machine);
            assertTrue(report.sha256.matches("[0-9a-f]{64}"));
            assertCacheIntact();
            assertArrayEquals(original, Files.readAllBytes(fixture.file.toPath()));

            Report repeated = ComponentTrial.run(cache, fixture.file, fixture.pin, plan);
            assertEquals(report.sha256, repeated.sha256);
            assertCacheIntact();
        }
    }

    @Test
    public void rejectsWrongPackagePin() throws IOException {
        Part component = new Part(NATIVE_NAME, elf32(X86));
        Fixture fixture = archive(component);
        Entry entry = component.entry(X86);
        Archive wrongDigest = new Archive(fixture.pin.filename, fixture.pin.size, WRONG_DIGEST);
        Archive wrongSize = new Archive(fixture.pin.filename, fixture.pin.size + 1, fixture.pin.sha256);
        assertRejected(new Fixture(fixture.file, wrongDigest), List.of(entry));
        assertRejected(new Fixture(fixture.file, wrongSize), List.of(entry));
    }

    @Test
    public void rejectsWrongComponentDigestAndSize() throws IOException {
        Part component = new Part(NATIVE_NAME, elf32(X86));
        Part data = new Part(DATA_NAME, DATA);
        Fixture fixture = archive(component, data);
        Entry valid = component.entry(X86);

        assertRejected(fixture, List.of(valid, new Entry(DATA_NAME, DATA.length, WRONG_DIGEST, 0)));
        assertRejected(fixture, List.of(valid, new Entry(DATA_NAME, DATA.length + 1, sha256(DATA), 0)));
    }

    @Test
    public void rejectsMissingAndRepeatedComponents() throws IOException {
        Part component = new Part(NATIVE_NAME, elf32(X86));
        Part missing = new Part(DATA_NAME, DATA);
        Fixture fixture = archive(component);
        Entry valid = component.entry(X86);

        assertRejected(fixture, List.of(valid, missing.entry(0)));
        assertRejected(fixture, List.of(valid, valid));
    }

    @Test
    public void rejectsUnexpectedCpuAndElfDeclaredAsData() throws IOException {
        Part arm = new Part(NATIVE_NAME, elf32(ARM));
        Fixture fixture = archive(arm);

        assertRejected(fixture, List.of(arm.entry(X86)));
        assertRejected(fixture, List.of(arm.entry(0)));
    }

    @Test
    public void rejectsUnrecognizedAndElf64Headers() throws IOException {
        Part invalid = new Part(NATIVE_NAME, new byte[52]);
        assertRejected(archive(invalid), List.of(invalid.entry(X86)));

        byte[] elf64 = elf32(X86);
        elf64[4] = 2;
        Part incompatible = new Part(NATIVE_NAME, elf64);
        assertRejected(archive(incompatible), List.of(incompatible.entry(X86)));
    }

    @Test
    public void rejectsMultipleArchitecturesInOnePlan() throws IOException {
        Part x86 = new Part(NATIVE_NAME, elf32(X86));
        Part arm = new Part("package/plugin/arm.so", elf32(ARM));
        assertRejected(archive(x86, arm), List.of(x86.entry(X86), arm.entry(ARM)));
    }

    @Test
    public void rejectsPathTraversalBeforeWritingOutsideCache() throws IOException {
        Part component = new Part(NATIVE_NAME, elf32(X86));
        Part escaped = new Part("../out-of-cache.txt", DATA);
        Fixture fixture = archive(component, escaped);
        assertRejected(fixture, List.of(component.entry(X86), escaped.entry(0)));
        assertFalse(new File(temporaryFolder.getRoot(), "out-of-cache.txt").exists());
    }

    @Test
    public void failsCleanlyWhenTheStagingDirectoryCannotBeCreated() throws IOException {
        Part component = new Part(NATIVE_NAME, elf32(X86));
        Fixture fixture = archive(component);

        assertThrows(IOException.class,
                () -> ComponentTrial.run(witness, fixture.file, fixture.pin, List.of(component.entry(X86))));
        assertCacheIntact();
    }

    private void assertRejected(Fixture fixture, List<Entry> plan) throws IOException {
        byte[] original = Files.readAllBytes(fixture.file.toPath());
        assertThrows(IOException.class, () -> ComponentTrial.run(cache, fixture.file, fixture.pin, plan));
        assertCacheIntact();
        assertArrayEquals(original, Files.readAllBytes(fixture.file.toPath()));
    }

    private void assertCacheIntact() throws IOException {
        assertArrayEquals(new String[] {witness.getName()}, Objects.requireNonNull(cache.list()));
        assertArrayEquals(WITNESS_DATA, Files.readAllBytes(witness.toPath()));
    }

    private Fixture archive(Part... parts) throws IOException {
        File file = File.createTempFile("trial-", ".zip", temporaryFolder.getRoot());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            for (Part part : parts) {
                zip.putNextEntry(new ZipEntry(part.name));
                zip.write(part.contents);
                zip.closeEntry();
            }
        }
        byte[] bytes = Files.readAllBytes(file.toPath());
        return new Fixture(file, new Archive(file.getName(), bytes.length, sha256(bytes)));
    }

    private static byte[] elf32(int machine) {
        ByteBuffer header = ByteBuffer.allocate(52).order(ByteOrder.LITTLE_ENDIAN);
        header.put(new byte[] {0x7f, 'E', 'L', 'F', 1, 1, 1});
        header.putShort(16, (short) 3); // ET_DYN
        header.putShort(18, (short) machine);
        header.putInt(20, 1); // EV_CURRENT
        header.putShort(40, (short) header.capacity());
        return header.array();
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private record Part(String name, byte[] contents) {
        private Entry entry(int machine) {
            return new Entry(name, contents.length, sha256(contents), machine);
        }
    }

    private record Fixture(File file, Archive pin) {}
}
