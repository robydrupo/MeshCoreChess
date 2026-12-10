package meshcorechess.fake;

/**
 * Packet sizes on air, as the firmware builds the packets (MeshCore commit 0ec90837). Checked against
 * {@code specs/codec/air-sizes.md}, which cites each piece.
 */
public final class AirSize {

    private static final int CIPHER_BLOCK_SIZE = 16;
    private static final int CIPHER_MAC_SIZE = 2;
    private static final int ACK_SIZE = 6;
    /** dest hash + src hash in a datagram. */
    private static final int HASHES = 2;
    /** timestamp (4) + flags (1) in front of a message's text. */
    private static final int MSG_HEADER = 5;

    private AirSize() {
    }

    /** A direct message with {@code text} bytes of text, sent with {@code attempt}. */
    public static int dm(int text, int attempt, int pathBytes, boolean scoped) {
        int plain = MSG_HEADER + text + (attempt > 3 ? 2 : 0);
        return packet(HASHES + CIPHER_MAC_SIZE + encrypted(plain), pathBytes, scoped);
    }

    /** A 6-byte ACK packet. */
    public static int ack(int pathBytes, boolean scoped) {
        return packet(ACK_SIZE, pathBytes, scoped);
    }

    /** The extra ACK sent when the receiver has multi_acks on. */
    public static int multiAck(int pathBytes, boolean scoped) {
        return packet(1 + ACK_SIZE, pathBytes, scoped);
    }

    /** An ACK carried in a returned path of {@code innerPathBytes}. */
    public static int pathReturn(int innerPathBytes, int pathBytes, boolean scoped) {
        int plain = 1 + innerPathBytes + 1 + ACK_SIZE;
        return packet(HASHES + CIPHER_MAC_SIZE + encrypted(plain), pathBytes, scoped);
    }

    /** header 1 + transport codes 4 (scoped flood only) + path_len 1 + path + payload. */
    private static int packet(int payload, int pathBytes, boolean scoped) {
        return 1 + (scoped ? 4 : 0) + 1 + pathBytes + payload;
    }

    /** AES-128 in whole blocks, the last one zero-padded. */
    private static int encrypted(int plain) {
        return CIPHER_BLOCK_SIZE * ((plain + CIPHER_BLOCK_SIZE - 1) / CIPHER_BLOCK_SIZE);
    }
}
