// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class ClassicManifestTest {
    private static final String ROOT = "NBT-AndroidAuto-Installer-fixture-python";
    private static final byte[] CONTENT = {1, 2, 3};
    private static final Map<String, byte[]> PAYLOAD = Map.of("slot/demo", CONTENT);
    private static final String WRONG_HASH = "0".repeat(64);
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void verifiesPublishedManifestWhenProvided() throws IOException {
        String path = System.getenv("NBT_CLASSIC_ZIP");
        assumeTrue(path != null && !path.isBlank());

        ClassicManifest.Report report = ClassicManifest.inspect(new File(path));

        assertEquals(43, report.verifiedFiles);
        assertEquals(15_786_216L, report.verifiedBytes);
    }

    @Test
    public void checksBytesAndSkipsCredentialNamedEntries() throws Exception {
        File archive = archive(manifest(
                row("slot/demo", "{slot}/demo", 3, digest(CONTENT)),
                row("slot/example.pem", "{slot}/example.pem", 3, WRONG_HASH)),
                Map.of("slot/demo", CONTENT, "slot/example.pem", CONTENT));

        ClassicManifest.Report report = inspectFixture(archive);

        assertEquals(1, report.verifiedFiles);
        assertEquals(3L, report.verifiedBytes);
    }

    @Test
    public void refusesWrongSizeAndDigest() throws Exception {
        reject(manifest(row("slot/demo", "{slot}/demo", 2, digest(CONTENT))), PAYLOAD);
        reject(manifest(row("slot/demo", "{slot}/demo", 3, WRONG_HASH)), PAYLOAD);
    }

    @Test
    public void refusesUnlistedAndMissingFiles() throws Exception {
        String unlisted = row("slot/demo", "{slot}/demo", 3, digest(CONTENT));
        reject(manifest(unlisted), Map.of("slot/demo", CONTENT, "slot/extra", CONTENT));
        reject(manifest(row("slot/absent", "{slot}/demo", 3, digest(CONTENT))), PAYLOAD);
    }

    @Test
    public void refusesDuplicateSourcesAndTargets() throws Exception {
        String original = row("slot/demo", "{slot}/demo", 3, digest(CONTENT));
        Map<String, byte[]> twoFiles = Map.of("slot/demo", CONTENT, "slot/extra", CONTENT);
        reject(manifest(original, row("slot/demo", "{slot}/extra", 3, digest(CONTENT))), twoFiles);
        reject(manifest(original, row("slot/extra", "{slot}/demo", 3, digest(CONTENT))), twoFiles);
    }

    @Test
    public void refusesAmbiguousMetadataAndTraversal() throws Exception {
        String valid = manifest(row("slot/demo", "{slot}/demo", 3, digest(CONTENT)));
        reject(valid.replace("\"layout\":\"slots\"", "\"layout\":\"slots\",\"layout\":\"slots\""), PAYLOAD);
        reject(valid.replace("\"size\":3", "\"size\":\"3\""), PAYLOAD);
        reject(valid + "{}", PAYLOAD);
        reject(valid.replace("slot/demo", "slot/../demo"), PAYLOAD);
        reject(valid.replace("{slot}/demo", "/../demo"), PAYLOAD);
    }

    private void reject(String manifest, Map<String, byte[]> files) throws Exception {
        File invalid = archive(manifest, files);
        IOException error = assertThrows(IOException.class, () -> inspectFixture(invalid));
        assertEquals("Invalid Classic NBT payload manifest", error.getMessage());
    }

    private static ClassicManifest.Report inspectFixture(File archive) throws Exception {
        ProjectionModule.Archive pin = new ProjectionModule.Archive(
                ROOT + ".zip", archive.length(), digest(Files.readAllBytes(archive.toPath())));
        return ClassicManifest.inspect(archive, pin);
    }

    private File archive(String manifest, Map<String, byte[]> files) throws IOException {
        File target = temp.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(target.toPath()))) {
            entry(zip, "manifest.json", manifest.getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                entry(zip, file.getKey(), file.getValue());
            }
        }
        return target;
    }

    private static void entry(ZipOutputStream zip, String path, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(ROOT + "/payload/" + path));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static String manifest(String... rows) {
        return "{\"version\":\"fixture+CLEAN\",\"layout\":\"slots\",\"files\":["
                + String.join(",", rows) + "]}";
    }

    private static String row(String source, String target, int size, String hash) {
        return "{\"source\":\"" + source + "\",\"target\":\"" + target + "\",\"mode\":\"644\","
                + "\"size\":" + size + ",\"sha256\":\"" + hash + "\"}";
    }

    private static String digest(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
