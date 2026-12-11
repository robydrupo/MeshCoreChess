package meshcorechess;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;

/**
 * core is shared by every app (MES-21), so it must not use a platform's classes: no Swing or AWT (desktop), no
 * Android, no Bluetooth library. The compiled classes are read, so a fully qualified name counts as much as an import.
 */
class CoreBoundaryTest {

    /** A class name in a compiled class's constant pool, alone or inside a type descriptor ("Ljava/awt/Point;"). */
    private static final Pattern PLATFORM =
            Pattern.compile("(?<![A-Za-z0-9_$/])L?(java/awt|javax/swing|android|androidx|org/simpleble)/[A-Za-z]");

    @Test
    void coreUsesNoPlatformClasses() throws IOException, URISyntaxException {
        Path location = Path.of(Client.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        // a folder of classes, or core's jar (Gradle puts the jar on the test classpath with test fixtures)
        try (FileSystem jar = Files.isDirectory(location) ? null : FileSystems.newFileSystem(location)) {
            Path classes = jar == null ? location : jar.getPath("/");
            assertEquals(List.of(), offenders(classes), "core classes that use a platform's classes");
        }
    }

    private static List<String> offenders(Path classes) throws IOException {
        try (Stream<Path> files = Files.walk(classes)) {
            List<Path> all = files.filter(p -> p.toString().endsWith(".class")).toList();
            assertTrue(all.size() > 20, "core's classes found in " + classes);
            return all.stream()
                    .filter(CoreBoundaryTest::usesPlatform)
                    .map(p -> classes.relativize(p).toString())
                    .sorted()
                    .toList();
        }
    }

    private static boolean usesPlatform(Path classFile) {
        try {
            return PLATFORM.matcher(new String(Files.readAllBytes(classFile), StandardCharsets.ISO_8859_1)).find();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
