package meshcorechess.fake;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** The simulated mesh's packet sizes match {@code specs/codec/air-sizes.md}, row by row. */
class AirSizeTableTest {

    @TestFactory
    Stream<DynamicTest> sizesMatchTheTable() throws Exception {
        return Files.readAllLines(Path.of("specs/codec/air-sizes.md")).stream()
                .filter(l -> l.startsWith("| ") && !l.startsWith("| case "))
                .map(l -> l.substring(2, l.length() - 2).split(" \\| "))
                .map(c -> DynamicTest.dynamicTest(c[0], () -> {
                    int path = Integer.parseInt(c[4]);
                    boolean scoped = c[5].equals("yes");
                    int actual = switch (c[1]) {
                        case "dm" -> AirSize.dm(Integer.parseInt(c[2]), Integer.parseInt(c[3]), path, scoped);
                        case "ack" -> AirSize.ack(path, scoped);
                        case "multi-ack" -> AirSize.multiAck(path, scoped);
                        case "path-return" -> AirSize.pathReturn(Integer.parseInt(c[6]), path, scoped);
                        default -> throw new IllegalArgumentException("unknown packet " + c[1]);
                    };
                    assertEquals(Integer.parseInt(c[7]), actual);
                }));
    }
}
