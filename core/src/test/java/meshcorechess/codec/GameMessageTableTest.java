package meshcorechess.codec;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;

/**
 * The game codec against {@code specs/codec/game-messages.md}: every text decodes to its meaning ("chat" = not a
 * game message), and every game message's meaning encodes back to exactly its text.
 */
class GameMessageTableTest {

    private static final Path TABLE = Path.of("specs/codec/game-messages.md");

    @TestFactory
    Stream<DynamicTest> gameCodecMatchesTheTable() throws Exception {
        return Files.readAllLines(TABLE).stream()
                .filter(l -> l.startsWith("| ") && !l.startsWith("| case "))
                .map(l -> l.substring(2, l.length() - 2).split(" \\| "))
                .map(c -> DynamicTest.dynamicTest(c[0], () -> {
                    String text = c[1].substring(1, c[1].length() - 1); // drop the backticks
                    String meaning = c[4];
                    // the row itself is consistent: length and hex of its text
                    assertEquals(Integer.parseInt(c[2]), text.getBytes(StandardCharsets.UTF_8).length, "bytes column");
                    assertEquals(c[3].replace(" ", ""),
                            HexFormat.of().formatHex(text.getBytes(StandardCharsets.UTF_8)), "hex column");

                    Optional<GameMessage> decoded = GameCodec.decode(text);
                    assertEquals(meaning, decoded.map(GameMeanings::of).orElse("chat"), "decoded meaning");
                    if (!meaning.equals("chat")) {
                        assertEquals(text, GameCodec.encode(GameMeanings.parse(meaning)), "encoded text");
                    }
                }));
    }
}
