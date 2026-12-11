package meshcorechess.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** The chess engine is reachable only through meshcorechess.rules (MES-6), so it can be replaced in one place. */
class EngineBoundaryTest {

    private static final Path MAIN = Path.of("core/src/main/java");
    private static final Path RULES = MAIN.resolve("meshcorechess/rules");

    @Test
    void onlyTheRulesPackageUsesChesslib() throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            List<String> offenders = files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.startsWith(RULES))
                    .filter(EngineBoundaryTest::mentionsChesslib)
                    .map(Path::toString)
                    .sorted()
                    .toList();
            assertEquals(List.of(), offenders);
        }
    }

    private static boolean mentionsChesslib(Path p) {
        try {
            return Files.readString(p).contains("com.github.bhlangonijr");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
