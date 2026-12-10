package meshcorechess.codec;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import meshcorechess.game.BoardDigitsAccess;
import meshcorechess.game.ChainHash;
import meshcorechess.game.Digits;
import meshcorechess.game.GameMessage.Colour;

/**
 * The chain hash against {@code specs/codec/chain-hash.md}. A row's input is one of: {@code MCC1 GG col} (start),
 * {@code MCCF GG SS board} (full-board reset), or {@code <step> + <move>}: the move after the row named
 * {@code <step>}. A step name refers to the first row with that name (the game in the table starts from the
 * White c0).
 */
class ChainHashTableTest {

    private static final Path TABLE = Path.of("specs/codec/chain-hash.md");

    @TestFactory
    List<DynamicTest> chainHashMatchesTheTable() throws Exception {
        Map<String, ChainHash> byStep = new HashMap<>();
        List<DynamicTest> tests = new ArrayList<>();
        for (String line : Files.readAllLines(TABLE)) {
            if (!line.startsWith("| c")) {
                continue;
            }
            String[] c = line.substring(2, line.length() - 2).split(" \\| ");
            String step = c[0];
            String input = c[2].substring(1, c[2].length() - 1);
            String hash = c[3];
            String check = c[4];
            // build the chain while reading, so later rows can refer to earlier ones; each row is its own test
            ChainHash[] computed = new ChainHash[1];
            RuntimeException[] error = new RuntimeException[1];
            try {
                computed[0] = compute(input, byStep);
                byStep.putIfAbsent(step, computed[0]);
            } catch (RuntimeException e) {
                error[0] = e;
            }
            tests.add(DynamicTest.dynamicTest(step + ": " + c[1], () -> {
                if (error[0] != null) {
                    throw error[0];
                }
                assertEquals(hash, HexFormat.of().formatHex(computed[0].bytes()), "hash");
                assertEquals(check, computed[0].check(), "CC");
            }));
        }
        return tests;
    }

    private static ChainHash compute(String input, Map<String, ChainHash> byStep) {
        if (input.startsWith("MCC1")) {
            return ChainHash.start(input.substring(4, 6), input.charAt(6) == 'w' ? Colour.WHITE : Colour.BLACK);
        }
        if (input.startsWith("MCCF")) {
            return ChainHash.fullBoard(input.substring(4, 6), Digits.valueOf(input, 6),
                    BoardDigitsAccess.decode(input.substring(8)));
        }
        String[] p = input.split(" \\+ ");
        ChainHash previous = byStep.get(p[0]);
        if (previous == null) {
            throw new IllegalStateException("no earlier row named " + p[0]);
        }
        String move = p[1];
        return previous.then(Digits.valueOf(move.charAt(0)), Digits.valueOf(move.charAt(1)),
                move.charAt(2) == '-' ? 0 : move.charAt(2));
    }
}
