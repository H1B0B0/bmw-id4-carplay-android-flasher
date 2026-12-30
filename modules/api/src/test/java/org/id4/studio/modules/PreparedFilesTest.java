// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.id4.studio.modules.ComponentTrial.Entry;
import org.id4.studio.modules.PreparedFiles.Item;
import org.id4.studio.modules.PreparedFiles.Report;
import org.id4.studio.modules.ProjectionModule.Archive;
import org.id4.studio.modules.ProjectionModule.Target;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class PreparedFilesTest {
    private static final String NATIVE_PATH = "plugin/bin/component.so";
    private static final String DATA_PATH = "plugin/data/menu.xml";
    private static final String WRONG_DIGEST = "0".repeat(64);
    private static final int X86 = 3;
    private static final int ARM = 40;
    private static final Part X86_COMPONENT = new Part("source/lib.so", elf32(X86));
    private static final Part ARM_COMPONENT = new Part("source/lib.so", elf32(ARM));
    private static final Part DATA = new Part("source/menu.xml", new byte[] {'m', 'e', 'n', 'u'});
    private static final Part EXTRA = new Part("source/unused.txt", new byte[] {'e', 'x', 't', 'r', 'a'});

    @Rule public final TemporaryFolder temporaryFolder = TemporaryFolder.builder().assureDeletion().build();

    private Path root;
    private Path current;
    private Path pending;
    private PreparedFiles prepared;

    @Before
    public void setup() throws IOException {
        root = temporaryFolder.newFolder("prepared").getCanonicalFile().toPath();
        Path target = directory(Target.NBT_CLASSIC);
        current = target.resolve("current");
        pending = target.resolve("pending");
        prepared = open(Target.NBT_CLASSIC);
    }

    @Test
    public void preservesVerifiedOutputAcrossInstancesAndRepeatedPreparation() throws IOException {
        Fixture fixture = archive(X86_COMPONENT, DATA, EXTRA);
        List<Item> plan = plan(X86_COMPONENT, X86);
        byte[] sourceArchive = Files.readAllBytes(fixture.file.toPath());
        assertNull(prepared.inspect(fixture.pin, plan));

        Report first = prepared.prepare(fixture.file, fixture.pin, plan);
        assertTrue(first.sha256.matches("[0-9a-f]{64}"));
        assertEquals(2, first.files);
        assertEquals(X86_COMPONENT.contents.length + DATA.contents.length, first.bytes);
        assertPublishedFiles(current, X86_COMPONENT);

        PreparedFiles reopened = open(Target.NBT_CLASSIC);
        assertSameReport(first, reopened.inspect(fixture.pin, plan));
        assertSameReport(first, reopened.prepare(fixture.file, fixture.pin, plan));
        assertPublishedFiles(current, X86_COMPONENT);
        assertArrayEquals(sourceArchive, Files.readAllBytes(fixture.file.toPath()));
        assertFalse(Files.exists(pending));
    }

    @Test
    public void preparesArmSeparatelyAndDoesNotDiscardAnotherTarget() throws IOException {
        Fixture classicArchive = archive(X86_COMPONENT, DATA);
        List<Item> classicPlan = plan(X86_COMPONENT, X86);
        Report classic = prepared.prepare(classicArchive.file, classicArchive.pin, classicPlan);
        Fixture evoArchive = archive(ARM_COMPONENT, DATA);
        List<Item> evoPlan = plan(ARM_COMPONENT, ARM);
        PreparedFiles evo = open(Target.EVO_ID4);
        assertNull(evo.inspect(evoArchive.pin, evoPlan));

        Report evoReport = evo.prepare(evoArchive.file, evoArchive.pin, evoPlan);
        assertSameReport(evoReport, open(Target.EVO_ID4).inspect(evoArchive.pin, evoPlan));
        assertPublishedFiles(directory(Target.EVO_ID4).resolve("current"), ARM_COMPONENT);
        evo.discard(evoPlan);

        assertNull(evo.inspect(evoArchive.pin, evoPlan));
        assertSameReport(classic, prepared.inspect(classicArchive.pin, classicPlan));
        assertPublishedFiles(current, X86_COMPONENT);
    }

    @Test
    public void rejectsWrongArchivePinAndChangedPlanWithoutModifyingPublishedFiles() throws IOException {
        Fixture fixture = archive(X86_COMPONENT, DATA);
        List<Item> plan = plan(X86_COMPONENT, X86);
        Archive wrongDigest = new Archive(fixture.pin.filename, fixture.pin.size, WRONG_DIGEST);
        Archive wrongSize = new Archive(fixture.pin.filename, fixture.pin.size + 1, fixture.pin.sha256);
        Archive wrongName = new Archive("different.zip", fixture.pin.size, fixture.pin.sha256);
        assertRejected(fixture, wrongDigest, plan);
        assertRejected(fixture, wrongSize, plan);

        Report first = prepared.prepare(fixture.file, fixture.pin, plan);
        List<Item> differentDestination = List.of(plan.get(0), DATA.item(0, "plugin/data/renamed.xml"));
        List<Item> differentSource = List.of(plan.get(0),
                new Item(new Entry(EXTRA.name, DATA.contents.length, sha256(DATA.contents), 0), DATA_PATH));
        assertThrows(IOException.class, () -> open(Target.NBT_CLASSIC).inspect(wrongDigest, plan));
        assertThrows(IOException.class, () -> open(Target.NBT_CLASSIC).inspect(wrongSize, plan));
        assertThrows(IOException.class, () -> open(Target.NBT_CLASSIC).inspect(wrongName, plan));
        assertThrows(IOException.class, () -> open(Target.NBT_CLASSIC).inspect(fixture.pin, differentDestination));
        assertThrows(IOException.class, () -> open(Target.NBT_CLASSIC).inspect(fixture.pin, differentSource));
        assertThrows(IOException.class, () -> prepared.prepare(fixture.file, fixture.pin, differentDestination));
        assertSameReport(first, prepared.inspect(fixture.pin, plan));
        assertPublishedFiles(current, X86_COMPONENT);
    }

    @Test
    public void rejectsAPreparedTreeMovedFromAnotherTarget() throws IOException {
        Fixture fixture = archive(X86_COMPONENT, DATA);
        List<Item> plan = plan(X86_COMPONENT, X86);
        prepared.prepare(fixture.file, fixture.pin, plan);

        Path evoDirectory = Files.createDirectory(directory(Target.EVO_ID4));
        Path moved = Files.move(current, evoDirectory.resolve("current"));

        assertThrows(IOException.class, () -> open(Target.EVO_ID4).inspect(fixture.pin, plan));
        assertPublishedFiles(moved, X86_COMPONENT);
    }

    @Test
    public void rejectsWrongComponentDigestAndSizeAndMissingOrInvalidMetadata() throws IOException {
        Part empty = new Part("source/empty.xml", new byte[0]);
        Fixture fixture = archive(X86_COMPONENT, DATA, empty);
        Item nativeFile = X86_COMPONENT.item(X86, NATIVE_PATH);

        assertRejected(fixture, fixture.pin, List.of(nativeFile,
                new Item(new Entry(DATA.name, DATA.contents.length, WRONG_DIGEST, 0), DATA_PATH)));
        assertRejected(fixture, fixture.pin, List.of(nativeFile,
                new Item(new Entry(DATA.name, DATA.contents.length + 1, sha256(DATA.contents), 0), DATA_PATH)));
        assertRejected(fixture, fixture.pin, List.of(nativeFile,
                new Item(new Entry(DATA.name, DATA.contents.length, "invalid", 0), DATA_PATH)));
        assertRejected(fixture, fixture.pin, List.of(nativeFile, EXTRA.item(0, DATA_PATH)));
        assertRejected(fixture, fixture.pin, List.of(nativeFile, empty.item(0, DATA_PATH)));
    }

    @Test
    public void rejectsWrongElfArchitectureAndPlansWithoutNativeComponents() throws IOException {
        Fixture fixture = archive(ARM_COMPONENT, DATA);
        assertRejected(fixture, fixture.pin, plan(ARM_COMPONENT, X86));
        assertRejected(fixture, fixture.pin, List.of(DATA.item(0, DATA_PATH)));
        assertRejected(fixture, fixture.pin, List.of(ARM_COMPONENT.item(0, NATIVE_PATH), DATA.item(0, DATA_PATH)));
    }

    @Test
    public void rejectsAliasedSourcesAndDestinationsAndFileDirectoryCollisions() throws IOException {
        Fixture fixture = archive(X86_COMPONENT, DATA);
        Item nativeFile = X86_COMPONENT.item(X86, NATIVE_PATH);
        for (String alias : List.of(NATIVE_PATH, "PLUGIN/BIN/component.so", NATIVE_PATH + "/child", "plugin/bin")) {
            assertRejected(fixture, fixture.pin, List.of(nativeFile, DATA.item(0, alias)));
        }
        assertRejected(fixture, fixture.pin,
                List.of(nativeFile, X86_COMPONENT.item(X86, "plugin/bin/second.so")));
    }

    @Test
    public void rejectsUnsafeRelativePathsWithoutTouchingOutsideFiles() throws IOException {
        Path outside = Files.write(temporaryFolder.getRoot().toPath().resolve("witness"), EXTRA.contents);
        Fixture fixture = archive(X86_COMPONENT, DATA);
        Item nativeFile = X86_COMPONENT.item(X86, NATIVE_PATH);
        for (String unsafe : List.of("../witness", "plugin/../../witness", "plugin/./menu.xml",
                "plugin//menu.xml", "plugin\\menu.xml", "plugin/CON.xml", "/witness", "C:/witness",
                outside.toString())) {
            assertRejected(fixture, fixture.pin, List.of(nativeFile, DATA.item(0, unsafe)));
        }
        assertArrayEquals(EXTRA.contents, Files.readAllBytes(outside));
        assertFalse(Files.exists(root.resolve("witness")));
    }

    @Test
    public void rechecksPublishedBytesAndDetectsSameSizeAlteration() throws IOException {
        Fixture fixture = archive(X86_COMPONENT, DATA);
        List<Item> plan = plan(X86_COMPONENT, X86);
        prepared.prepare(fixture.file, fixture.pin, plan);
        byte[] altered = DATA.contents.clone();
        altered[0] = 'x';
        Path data = Files.write(current.resolve(DATA_PATH), altered);

        PreparedFiles reopened = open(Target.NBT_CLASSIC);
        assertThrows(IOException.class, () -> reopened.inspect(fixture.pin, plan));
        assertArrayEquals(altered, Files.readAllBytes(data));
        assertArrayEquals(X86_COMPONENT.contents, Files.readAllBytes(current.resolve(NATIVE_PATH)));
    }

    @Test
    public void refusesToDiscardAWorkspaceContainingAForeignFile() throws IOException {
        Fixture fixture = archive(X86_COMPONENT, DATA);
        List<Item> plan = plan(X86_COMPONENT, X86);
        Report before = prepared.prepare(fixture.file, fixture.pin, plan);
        Path foreign = Files.write(current.resolve("plugin/foreign.txt"), EXTRA.contents);

        PreparedFiles reopened = open(Target.NBT_CLASSIC);
        assertThrows(IOException.class, () -> reopened.discard(plan));
        assertArrayEquals(EXTRA.contents, Files.readAllBytes(foreign));
        Files.delete(foreign);
        assertSameReport(before, reopened.inspect(fixture.pin, plan));
        assertPublishedFiles(current, X86_COMPONENT);
    }

    @Test
    public void recoversPartialPendingFilesAndCanExplicitlyDiscardTheResult() throws IOException {
        Fixture fixture = archive(X86_COMPONENT, DATA);
        List<Item> plan = plan(X86_COMPONENT, X86);
        Path incomplete = pending.resolve(NATIVE_PATH);
        Files.createDirectories(incomplete.getParent());
        Files.write(incomplete, new byte[] {0x7f, 'E'});

        PreparedFiles reopened = open(Target.NBT_CLASSIC);
        assertFalse(Files.exists(current));
        Report report = reopened.prepare(fixture.file, fixture.pin, plan);
        assertSameReport(report, prepared.inspect(fixture.pin, plan));
        assertFalse(Files.exists(pending));
        assertPublishedFiles(current, X86_COMPONENT);

        prepared.discard(plan);
        prepared.discard(plan);
        assertNull(reopened.inspect(fixture.pin, plan));
        assertFalse(Files.exists(current));
        assertFalse(Files.exists(pending));
    }

    @Test
    public void canExplicitlyDiscardAnInterruptedPreparationWithoutPublishingIt() throws IOException {
        Fixture fixture = archive(X86_COMPONENT, DATA);
        List<Item> plan = plan(X86_COMPONENT, X86);
        Path incomplete = pending.resolve(DATA_PATH);
        Files.createDirectories(incomplete.getParent());
        Files.write(incomplete, new byte[] {'m'});

        open(Target.NBT_CLASSIC).discard(plan);

        assertFalse(Files.exists(pending));
        assertFalse(Files.exists(current));
        assertNull(prepared.inspect(fixture.pin, plan));
    }

    private Path directory(Target target) {
        return root.resolve("prepared-" + target.name());
    }

    private PreparedFiles open(Target target) {
        return new PreparedFiles(root.toFile(), target);
    }

    private void assertRejected(Fixture fixture, Archive pin, List<Item> plan) {
        assertThrows(IOException.class, () -> prepared.prepare(fixture.file, pin, plan));
        assertFalse(Files.exists(current));
    }

    private static void assertPublishedFiles(Path published, Part component) throws IOException {
        assertArrayEquals(component.contents, Files.readAllBytes(published.resolve(NATIVE_PATH)));
        assertArrayEquals(DATA.contents, Files.readAllBytes(published.resolve(DATA_PATH)));
        try (var paths = Files.walk(published)) {
            List<Path> components = paths.filter(Files::isRegularFile).sorted().toList();
            assertEquals(List.of(published.resolve(".prepared-v1"), published.resolve(NATIVE_PATH),
                    published.resolve(DATA_PATH)), components);
        }
    }

    private static void assertSameReport(Report expected, Report actual) {
        assertEquals(expected.files, actual.files);
        assertEquals(expected.bytes, actual.bytes);
        assertEquals(expected.sha256, actual.sha256);
    }

    private Fixture archive(Part... parts) throws IOException {
        File file = File.createTempFile("prepared-", ".zip", temporaryFolder.getRoot());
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

    private static List<Item> plan(Part component, int machine) {
        return List.of(component.item(machine, NATIVE_PATH), DATA.item(0, DATA_PATH));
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
        private Item item(int machine, String relative) {
            return new Item(new Entry(name, contents.length, sha256(contents), machine), relative);
        }
    }

    private record Fixture(File file, Archive pin) {}
}
