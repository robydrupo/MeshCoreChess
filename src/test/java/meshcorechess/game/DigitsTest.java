package meshcorechess.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Base64url digits, squares and the ply wrap (docs/protocol.md §3.1, §6.3). */
class DigitsTest {

    @Test
    void everyTwoDigitValueRoundTrips() {
        for (int v = 0; v <= 4095; v++) {
            assertEquals(v, Digits.valueOf(Digits.two(v), 0));
        }
    }

    @Test
    void theAlphabetIsBase64UrlInOrder() {
        assertEquals('A', Digits.one(0));
        assertEquals('a', Digits.one(26));
        assertEquals('0', Digits.one(52));
        assertEquals('-', Digits.one(62));
        assertEquals('_', Digits.one(63));
    }

    @Test
    void charactersOutsideTheAlphabetAreNotDigits() {
        for (char c : "~ *+/=!\0é".toCharArray()) {
            assertEquals(-1, Digits.valueOf(c), "char " + (int) c);
        }
    }

    @Test
    void valuesThatDoNotFitAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> Digits.one(64));
        assertThrows(IllegalArgumentException.class, () -> Digits.one(-1));
        assertThrows(IllegalArgumentException.class, () -> Digits.two(4096));
        assertThrows(IllegalArgumentException.class, () -> Digits.two(-1));
    }

    @Test
    void squaresAreNumberedFromA1ToH8() {
        GameMessage.Move m = (GameMessage.Move) GameCodec.decode("~MKqABAc-3x").orElseThrow(); // a1 = A
        assertEquals(0, m.from());
        m = (GameMessage.Move) GameCodec.decode("~MKqAB_c-3x").orElseThrow(); // h8 = _
        assertEquals(63, m.from());
    }

    @Test
    void plyIsSentModulo4096() {
        for (int ply : new int[] {4096, 8191, 12_288}) {
            String text = GameCodec.encode(new GameMessage.Resign("Kq", ply, "3x", false));
            assertEquals(ply % 4096, ((GameMessage.Resign) GameCodec.decode(text).orElseThrow()).ply());
        }
    }
}
