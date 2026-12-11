package meshcorechess.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import meshcorechess.game.GameMessage.CloseReason;
import meshcorechess.game.GameMessage.Colour;
import meshcorechess.game.GameMessage.DrawAction;

/**
 * The size guarantee (docs/protocol.md §4.3): a message's length depends only on its type, never on its values,
 * so nothing can grow as a game goes on. Thousands of random messages of every type, with any ply, square, game,
 * checksum and board.
 */
class MessageSizeTest {

    private static final Map<Class<?>, Integer> SIZE = Map.of(
            GameMessage.Invite.class, 6, GameMessage.Accept.class, 5, GameMessage.Close.class, 5,
            GameMessage.Move.class, 11, GameMessage.Draw.class, 9, GameMessage.Resign.class, 8,
            GameMessage.Status.class, 8, GameMessage.BoardRequest.class, 8, GameMessage.FullBoard.class, 54);

    private final Random random = new Random(42);

    @Test
    void everyMessageHasTheFixedSizeOfItsType() {
        for (int i = 0; i < 20_000; i++) {
            GameMessage m = randomMessage();
            int bytes = GameCodec.encode(m).getBytes(StandardCharsets.UTF_8).length;
            assertEquals(SIZE.get(m.getClass()), bytes, m.toString());
        }
    }

    @Test
    void allButTheFullBoardFitOneEncryptedBlock() {
        // one AES block holds 16 bytes: 5 of message header (timestamp, flags) + at most 11 of text (§2, §4.1)
        SIZE.forEach((type, size) -> {
            if (type != GameMessage.FullBoard.class) {
                assertTrue(size <= 11, type.getSimpleName());
            }
        });
    }

    private GameMessage randomMessage() {
        String game = Digits.two(random.nextInt(4096));
        String check = Digits.two(random.nextInt(4096));
        int ply = random.nextInt(1_000_000);
        boolean confirm = random.nextBoolean();
        return switch (random.nextInt(9)) {
            case 0 -> new GameMessage.Invite(game, random.nextBoolean() ? Colour.WHITE : Colour.BLACK,
                    1 + random.nextInt(64), confirm);
            case 1 -> new GameMessage.Accept(game, 1 + random.nextInt(64), confirm);
            case 2 -> new GameMessage.Close(game, CloseReason.values()[random.nextInt(5)]);
            case 3 -> new GameMessage.Move(game, ply, random.nextInt(64), random.nextInt(64),
                    "\0qrbn".charAt(random.nextInt(5)), check, confirm);
            case 4 -> new GameMessage.Draw(game, ply, DrawAction.values()[random.nextInt(3)], check, confirm);
            case 5 -> new GameMessage.Resign(game, ply, check, confirm);
            case 6 -> new GameMessage.Status(game, ply, check);
            case 7 -> new GameMessage.BoardRequest(game, ply, check);
            default -> new GameMessage.FullBoard(game, ply, randomBoard(), check);
        };
    }

    private Board randomBoard() {
        int[] values = {0, 1, 2, 3, 4, 5, 6, 9, 10, 11, 12, 13, 14};
        int[] squares = new int[64];
        for (int i = 0; i < 64; i++) {
            squares[i] = values[random.nextInt(values.length)];
        }
        return new Board(squares, random.nextBoolean(), random.nextInt(16), random.nextInt(9), random.nextInt(256));
    }
}
