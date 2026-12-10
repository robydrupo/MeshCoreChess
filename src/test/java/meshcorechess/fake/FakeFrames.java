package meshcorechess.fake;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Builds the frames a companion radio sends to the app, written straight from the firmware (MeshCore commit
 * 0ec90837, {@code examples/companion_radio/MyMesh.cpp}), separately from the client's own codec. Integers are
 * little-endian, as on the radio.
 */
final class FakeFrames {

    static final int RESP_CODE_ERR = 1;
    static final int RESP_CODE_CONTACTS_START = 2;
    static final int RESP_CODE_CONTACT = 3;
    static final int RESP_CODE_END_OF_CONTACTS = 4;
    static final int RESP_CODE_SELF_INFO = 5;
    static final int RESP_CODE_CURR_TIME = 9;
    static final int RESP_CODE_DEVICE_INFO = 13;

    static final int ERR_CODE_UNSUPPORTED_CMD = 1;

    static final int ADV_TYPE_CHAT = 1;
    static final int OUT_PATH_UNKNOWN = 0xff;
    static final int MAX_PATH_SIZE = 64;

    private FakeFrames() {
    }

    /** RESP_CODE_DEVICE_INFO, reply to CMD_DEVICE_QUERY (MyMesh.cpp:1045-1064). */
    static byte[] deviceInfo(int firmwareVerCode, int maxContacts, int maxChannels, int blePin, String buildDate,
                             String model, String version, boolean repeat, int pathHashMode) {
        Out o = new Out();
        o.u8(RESP_CODE_DEVICE_INFO);
        o.u8(firmwareVerCode);
        o.u8(maxContacts / 2);
        o.u8(maxChannels);
        o.u32(blePin);
        o.fixed(buildDate, 12);
        o.fixed(model, 40);
        o.fixed(version, 20);
        o.u8(repeat ? 1 : 0);
        o.u8(pathHashMode);
        return o.bytes();
    }

    /** RESP_CODE_SELF_INFO, reply to CMD_APP_START (MyMesh.cpp:1065-1107). */
    static byte[] selfInfo(String name, byte[] publicKey, int txPower, int maxTxPower, long freqKhz, long bwHz,
                           int sf, int cr) {
        Out o = new Out();
        o.u8(RESP_CODE_SELF_INFO);
        o.u8(ADV_TYPE_CHAT);
        o.u8(txPower);
        o.u8(maxTxPower);
        o.raw(publicKey);
        o.u32(0); // lat
        o.u32(0); // lon
        o.u8(0); // multi_acks
        o.u8(0); // advert_loc_policy
        o.u8(0); // telemetry modes
        o.u8(0); // manual_add_contacts
        o.u32(freqKhz);
        o.u32(bwHz);
        o.u8(sf);
        o.u8(cr);
        o.raw(name.getBytes(StandardCharsets.UTF_8)); // not terminated
        return o.bytes();
    }

    /** RESP_CODE_CONTACTS_START (MyMesh.cpp:1242-1246): the total number of contacts. */
    static byte[] contactsStart(int total) {
        Out o = new Out();
        o.u8(RESP_CODE_CONTACTS_START);
        o.u32(total);
        return o.bytes();
    }

    /** RESP_CODE_CONTACT (writeContactRespFrame, MyMesh.cpp:171-192), here with no known path. */
    static byte[] contact(String name, byte[] publicKey, int type, long lastAdvert, long lastmod) {
        Out o = new Out();
        o.u8(RESP_CODE_CONTACT);
        o.raw(publicKey);
        o.u8(type);
        o.u8(0); // flags
        o.u8(OUT_PATH_UNKNOWN);
        o.raw(new byte[MAX_PATH_SIZE]);
        o.fixed(name, 32);
        o.u32(lastAdvert);
        o.u32(0); // lat
        o.u32(0); // lon
        o.u32(lastmod);
        return o.bytes();
    }

    /** RESP_CODE_END_OF_CONTACTS (MyMesh.cpp:2582-2586): the most recent lastmod. */
    static byte[] endOfContacts(long mostRecentLastmod) {
        Out o = new Out();
        o.u8(RESP_CODE_END_OF_CONTACTS);
        o.u32(mostRecentLastmod);
        return o.bytes();
    }

    /** RESP_CODE_CURR_TIME, reply to CMD_GET_DEVICE_TIME (MyMesh.cpp:1272-1277). */
    static byte[] currTime(long epochSeconds) {
        Out o = new Out();
        o.u8(RESP_CODE_CURR_TIME);
        o.u32(epochSeconds);
        return o.bytes();
    }

    /** RESP_CODE_ERR with an error code (writeErrFrame). */
    static byte[] error(int code) {
        return new byte[] {RESP_CODE_ERR, (byte) code};
    }

    private static final class Out {
        private final ByteArrayOutputStream b = new ByteArrayOutputStream();

        void u8(int v) {
            b.write(v & 0xff);
        }

        void u32(long v) {
            for (int i = 0; i < 4; i++) {
                b.write((int) (v >>> (8 * i)) & 0xff);
            }
        }

        void raw(byte[] bytes) {
            b.writeBytes(bytes);
        }

        /** A zero-padded string field of fixed size (strzcpy: always leaves room for the terminator). */
        void fixed(String s, int size) {
            byte[] field = new byte[size];
            byte[] text = s.getBytes(StandardCharsets.UTF_8);
            System.arraycopy(text, 0, field, 0, Math.min(text.length, size - 1));
            b.writeBytes(field);
        }

        byte[] bytes() {
            return b.toByteArray();
        }
    }
}
