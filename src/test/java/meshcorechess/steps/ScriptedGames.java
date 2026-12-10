package meshcorechess.steps;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** Move lists from src/test/resources/games: "#" lines are comments, moves are e2e4 / c7d8q. */
final class ScriptedGames {

    private ScriptedGames() {
    }

    static List<String> read(String name) throws IOException {
        try (InputStream in = ScriptedGames.class.getResourceAsStream("/games/" + name + ".txt")) {
            if (in == null) {
                throw new IOException("no scripted game " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(l -> !l.startsWith("#"))
                    .flatMap(l -> Arrays.stream(l.trim().split("\\s+")))
                    .filter(m -> !m.isEmpty())
                    .toList();
        }
    }
}
