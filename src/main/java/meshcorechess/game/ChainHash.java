package meshcorechess.game;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * The running hash of a game (docs/protocol.md §3.4). Immutable: each step returns a new hash. {@link #check()} is
 * the 2-digit {@code CC} sent in every message after the invite. Inputs are the ASCII characters sent on air.
 */
public final class ChainHash {

    private final byte[] hash;

    private ChainHash(byte[] hash) {
        this.hash = hash;
    }

    /** {@code c0}: a new game, from its ID and the inviter's colour. */
    public static ChainHash start(String game, GameMessage.Colour inviter) {
        return new ChainHash(sha256(ascii("MCC1" + game + (inviter == GameMessage.Colour.WHITE ? 'w' : 'b'))));
    }

    /** {@code cF}: after a full-board reset. */
    public static ChainHash fullBoard(String game, int ply, Board board) {
        return new ChainHash(sha256(ascii("MCCF" + game + Digits.two(Math.floorMod(ply, 4096))
                + BoardDigits.encode(board))));
    }

    /** The hash after one more move ({@code promotion} 0 when there is none). */
    public ChainHash then(int from, int to, char promotion) {
        String move = "" + Digits.one(from) + Digits.one(to) + (promotion == 0 ? '-' : promotion);
        return new ChainHash(sha256(hash, ascii(move)));
    }

    /** All 32 bytes. */
    public byte[] bytes() {
        return hash.clone();
    }

    /** {@code CC}: the first 12 bits as 2 digits. */
    public String check() {
        return Digits.two(((hash[0] & 0xff) << 4) | ((hash[1] & 0xff) >> 4));
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] sha256(byte[]... parts) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            for (byte[] p : parts) {
                d.update(p);
            }
            return d.digest();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}
