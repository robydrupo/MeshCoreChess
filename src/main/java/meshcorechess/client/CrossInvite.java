package meshcorechess.client;

import java.util.Arrays;

import meshcorechess.game.Digits;

/**
 * Two players invited each other before either invite arrived (protocol §8.1): the invite with the lower game ID
 * wins; with equal IDs, the one from the lower key prefix. Both clients apply it and reach the same answer.
 */
final class CrossInvite {

    /** Messages carry the 6-byte key prefix (MyMesh.cpp:438-439), so that is what both sides can compare. */
    private static final int KEY_PREFIX = 6;

    private CrossInvite() {
    }

    /** Whether the received invite wins over the one this client sent. */
    static boolean theirsWins(String myGame, byte[] myKey, String theirGame, byte[] theirKey) {
        int mine = Digits.valueOf(myGame, 0);
        int theirs = Digits.valueOf(theirGame, 0);
        if (mine != theirs) {
            return theirs < mine;
        }
        return Arrays.compareUnsigned(prefix(theirKey), prefix(myKey)) < 0;
    }

    private static byte[] prefix(byte[] key) {
        return Arrays.copyOf(key, KEY_PREFIX);
    }
}
