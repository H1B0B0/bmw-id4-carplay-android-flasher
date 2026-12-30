package org.id4.studio;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import static java.nio.charset.StandardCharsets.UTF_8;

/** UTF-8 test fixtures on the JDK and Android unit-test compile classpaths. */
final class FixtureText {
    static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), UTF_8);
    }
    static Path write(Path file, String text) throws IOException {
        return Files.write(file, text.getBytes(UTF_8));
    }
}
