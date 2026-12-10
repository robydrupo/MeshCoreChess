package meshcorechess.fake;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The privacy rule (protocol §11) checked over what the client writes: saved files hold only the opponent's 6-byte
 * key prefix (no name, no longer part of a key, no path); log lines are readable but hold no name, no part of a key
 * and no chat text (moves may be logged: owner's decision, MES-19).
 */
public final class PrivacyCheck {

    /** The only lines a saved game may have. */
    private static final Set<String> FILE_KEYS = Set.of("format", "game", "opponent key prefix", "you play",
            "inviter plays", "start", "moves", "chain hash", "ended", "draw offer", "board differs", "asked for board",
            "my last move", "last sent", "in flight", "in flight is", "in flight state", "in flight attempt", "waiting",
            "delivered at", "last heard", "last nudge");

    /** A log line: date, time, a topic in capitals, then words. */
    private static final Pattern LOG_LINE = Pattern.compile(
            "\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3} [A-Z]+ +\\S.*");

    private PrivacyCheck() {
    }

    /** {@code names}: every node name in the test; their keys are the fake keys of those names. */
    public static void savedFile(String file, byte[] bytes, Collection<String> names) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        String lower = text.toLowerCase(Locale.ROOT);
        for (String name : names) {
            assertFalse(lower.contains(name.toLowerCase(Locale.ROOT)), file + " holds the name " + name);
            byte[] key = FakeKeys.forName(name);
            String seven = HexFormat.of().formatHex(key, 0, 7);
            assertFalse(lower.contains(seven), file + " holds more than 6 bytes of " + name + "'s key");
            assertFalse(indexOf(bytes, java.util.Arrays.copyOf(key, 7)) >= 0, file + " holds " + name + "'s key raw");
        }
        for (String line : text.split("\n")) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int colon = line.indexOf(": ");
            assertTrue(colon > 0 && FILE_KEYS.contains(line.substring(0, colon)), file + " has the line " + line);
        }
    }

    /** {@code names}: every node name in the test; {@code chat}: every chat text the clients sent or received. */
    public static void logLines(List<String> lines, Collection<String> names, Collection<String> chat) {
        for (String line : lines) {
            assertTrue(LOG_LINE.matcher(line).matches(), "log line not in the log format: " + line);
            String lower = line.toLowerCase(Locale.ROOT);
            for (String name : names) {
                assertFalse(lower.contains(name.toLowerCase(Locale.ROOT)), "log line holds the name " + name + ": "
                        + line);
                String prefix = HexFormat.of().formatHex(FakeKeys.forName(name), 0, 6);
                assertFalse(lower.contains(prefix), "log line holds " + name + "'s key: " + line);
            }
            for (String text : chat) {
                assertFalse(line.contains(text), "log line holds chat text: " + line);
            }
        }
    }

    private static int indexOf(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= hay.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
