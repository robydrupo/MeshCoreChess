package meshcorechess.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import meshcorechess.game.Digits;

/** The crossed-invites rule (protocol §8.1): lower game ID wins, then lower key prefix. */
class CrossInviteTest {

    private static final byte[] LOW = {0x10, 0, 0, 0, 0, 0, 1};
    private static final byte[] HIGH = {(byte) 0x90, 0, 0, 0, 0, 0, 0}; // unsigned compare: 0x90 > 0x10

    @Test
    void theLowerGameIdWins() {
        assertTrue(CrossInvite.theirsWins("Kq", HIGH, "Aa", LOW));
        assertTrue(CrossInvite.theirsWins("Kq", LOW, "Aa", HIGH), "the game ID decides before the key");
        assertFalse(CrossInvite.theirsWins("Aa", HIGH, "Kq", LOW));
    }

    @Test
    void gameIdsCompareByValueNotByCharacter() {
        // as digits a = 26 and 0 = 52, but in ASCII '0' sorts before 'a'
        assertTrue(CrossInvite.theirsWins("A0", HIGH, "Aa", LOW), "a = 26 < 0 = 52");
    }

    @Test
    void equalGameIdsAreDecidedByTheLowerKeyPrefixAsUnsignedBytes() {
        assertTrue(CrossInvite.theirsWins("Kq", HIGH, "Kq", LOW));
        assertFalse(CrossInvite.theirsWins("Kq", LOW, "Kq", HIGH));
    }

    @Test
    void bothSidesAgree() {
        for (int i = 0; i < 200; i++) {
            String a = Digits.two(i * 17 % 4096);
            String b = Digits.two(i * 31 % 4096);
            byte[] ka = {(byte) i, 1};
            byte[] kb = {(byte) (255 - i), 2};
            assertNotEquals(CrossInvite.theirsWins(a, ka, b, kb), CrossInvite.theirsWins(b, kb, a, ka),
                    a + " vs " + b + ": exactly one side's invite wins");
        }
    }
}
