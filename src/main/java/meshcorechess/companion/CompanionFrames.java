package meshcorechess.companion;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import meshcorechess.client.Contact;

/**
 * Companion protocol frames (https://docs.meshcore.io/companion_protocol/ and the firmware,
 * {@code examples/companion_radio/MyMesh.cpp} at MeshCore commit 0ec90837). Integers are little-endian.
 */
public final class CompanionFrames {

    public static final int CMD_APP_START = 1;
    public static final int CMD_GET_CONTACTS = 4;
    public static final int CMD_GET_DEVICE_TIME = 5;
    public static final int CMD_DEVICE_QUERY = 22;

    public static final int RESP_CODE_CONTACT = 3;
    public static final int RESP_CODE_END_OF_CONTACTS = 4;
    public static final int RESP_CODE_SELF_INFO = 5;
    public static final int RESP_CODE_DEVICE_INFO = 13;

    /** The protocol version this client speaks: 3 = messages with SNR (V3 frames). */
    public static final int APP_PROTOCOL_VERSION = 3;
    public static final String APP_NAME = "MeshCoreChess";

    private static final int PUB_KEY_SIZE = 32;
    private static final int MAX_PATH_SIZE = 64;
    private static final int CONTACT_NAME_SIZE = 32;
    /** code + key + type + flags + out_path_len + path + name + last_advert + lat + lon + lastmod. */
    private static final int CONTACT_FRAME_SIZE = 1 + PUB_KEY_SIZE + 3 + MAX_PATH_SIZE + CONTACT_NAME_SIZE + 16;

    private CompanionFrames() {
    }

    /** CMD_DEVICE_QUERY: the protocol version the app speaks (MyMesh.cpp:1045-1046). */
    public static byte[] deviceQuery() {
        return new byte[] {CMD_DEVICE_QUERY, APP_PROTOCOL_VERSION};
    }

    /** CMD_APP_START: 7 reserved bytes, then the app name (MyMesh.cpp:1065-1069). */
    public static byte[] appStart() {
        byte[] name = APP_NAME.getBytes(StandardCharsets.US_ASCII);
        byte[] f = new byte[8 + name.length];
        f[0] = CMD_APP_START;
        System.arraycopy(name, 0, f, 8, name.length);
        return f;
    }

    /** CMD_GET_DEVICE_TIME (MyMesh.cpp:1272). */
    public static byte[] getDeviceTime() {
        return new byte[] {CMD_GET_DEVICE_TIME};
    }

    /** CMD_GET_CONTACTS without the optional "since" (MyMesh.cpp:1229). */
    public static byte[] getContacts() {
        return new byte[] {CMD_GET_CONTACTS};
    }

    /** RESP_CODE_CONTACT (writeContactRespFrame, MyMesh.cpp:171-192). */
    public static Contact decodeContact(byte[] f) {
        if (f.length < CONTACT_FRAME_SIZE || (f[0] & 0xff) != RESP_CODE_CONTACT) {
            throw new IllegalArgumentException("not a contact frame");
        }
        byte[] key = Arrays.copyOfRange(f, 1, 1 + PUB_KEY_SIZE);
        int nameAt = 1 + PUB_KEY_SIZE + 3 + MAX_PATH_SIZE;
        return new Contact(zeroTerminated(f, nameAt, CONTACT_NAME_SIZE), key);
    }

    private static String zeroTerminated(byte[] f, int from, int size) {
        int end = from;
        while (end < from + size && f[end] != 0) {
            end++;
        }
        return new String(f, from, end - from, StandardCharsets.UTF_8);
    }
}
