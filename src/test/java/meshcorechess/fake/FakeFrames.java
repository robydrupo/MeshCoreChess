package meshcorechess.fake;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Builds the frames a companion radio sends to the app, written straight from the firmware (MeshCore commit
 * 0ec90837, {@code examples/companion_radio/MyMesh.cpp}), separately from the client's own codec. Integers are
 * little-endian, as on the radio. Checked against {@code specs/codec/frames.md} by {@code FakeFramesTableTest}.
 */
final class FakeFrames {

    static final int RESP_CODE_OK = 0;
    static final int RESP_CODE_ERR = 1;
    static final int RESP_CODE_CONTACTS_START = 2;
    static final int RESP_CODE_CONTACT = 3;
    static final int RESP_CODE_END_OF_CONTACTS = 4;
    static final int RESP_CODE_SELF_INFO = 5;
    static final int RESP_CODE_SENT = 6;
    static final int RESP_CODE_CURR_TIME = 9;
    static final int RESP_CODE_NO_MORE_MESSAGES = 10;
    static final int RESP_CODE_CONTACT_MSG_RECV_V3 = 16;
    static final int PUSH_CODE_ADVERT = 0x80; // MyMesh.cpp:117
    static final int PUSH_CODE_PATH_UPDATED = 0x81;
    static final int PUSH_CODE_SEND_CONFIRMED = 0x82;
    static final int PUSH_CODE_MSG_WAITING = 0x83;
    static final int TXT_TYPE_PLAIN = 0;
    /** Path byte of a received message that came direct (MyMesh.cpp:442). */
    static final int PATH_DIRECT = 0xff;
    static final int RESP_CODE_DEVICE_INFO = 13;

    static final int ERR_CODE_UNSUPPORTED_CMD = 1;

    /** ADV_TYPE_* (src/helpers/AdvertDataHelpers.h:7-11), indexed by value. */
    static final List<String> ADV_TYPES = List.of("none", "chat", "repeater", "room", "sensor");
    static final int ADV_TYPE_CHAT = 1;
    static final int OUT_PATH_UNKNOWN = 0xff;
    static final int MAX_PATH_SIZE = 64;

    /** A contact's stored route: hop count, bytes per hop ID, and the hop IDs. Null path = unknown. */
    record Route(int hops, int hashSize, byte[] path) {
        static final Route UNKNOWN = new Route(0, 0, null);

        /** out_path_len: hop count in the low 6 bits, hash size − 1 in the top 2 (see knowledge/paths.md). */
        int outPathLen() {
            return path == null ? OUT_PATH_UNKNOWN : ((hashSize - 1) << 6) | hops;
        }
    }

    /** The radio's own settings, as reported in SELF_INFO. */
    record SelfInfo(String name, byte[] publicKey, int type, int txPower, int maxTxPower, double lat, double lon,
                    int multiAcks, int advertLocPolicy, int telemetry, int manualAdd, long freqKhz, long bwHz,
                    int sf, int cr) {
    }

    private FakeFrames() {
    }

    /** Builds a frame from a codec-table meaning (frame name, fields, and the quoted text if any). */
    static byte[] fromMeaning(String name, Map<String, String> f, String text) {
        return switch (name) {
            case "ok" -> ok();
            case "error" -> error(Integer.parseInt(f.get("code")));
            case "self_info" -> selfInfo(new SelfInfo(f.get("name"), hex(f.get("key")),
                    ADV_TYPES.indexOf(f.get("type")), num(f, "tx_power"), num(f, "max_tx_power"),
                    Double.parseDouble(f.get("lat")), Double.parseDouble(f.get("lon")), num(f, "multi_acks"),
                    num(f, "advert_loc_policy"), Integer.decode(f.get("telemetry")), num(f, "manual_add"),
                    Long.parseLong(f.get("freq_khz")), Long.parseLong(f.get("bw_hz")), num(f, "sf"), num(f, "cr")));
            case "device_info" -> deviceInfo(num(f, "firmware"), num(f, "max_contacts"), num(f, "max_channels"),
                    num(f, "ble_pin"), f.get("build"), f.get("model"), f.get("version"), num(f, "repeat") == 1,
                    num(f, "path_hash_mode"));
            case "contacts_start" -> contactsStart(num(f, "total"));
            case "contact" -> contact(f.get("name"), hex(f.get("key")), ADV_TYPES.indexOf(f.get("type")),
                    num(f, "flags"), route(f.get("path"), f.get("route")), Long.parseLong(f.get("last_advert")),
                    Double.parseDouble(f.get("lat")), Double.parseDouble(f.get("lon")),
                    Long.parseLong(f.get("lastmod")));
            case "end_of_contacts" -> endOfContacts(Long.parseLong(f.get("lastmod")));
            case "curr_time" -> currTime(Long.parseLong(f.get("time")));
            case "sent" -> sent(f.get("route").equals("flood"), Long.decode(f.get("ack")),
                    Long.parseLong(f.get("timeout_ms")));
            case "contact_message_v3" -> contactMessageV3(hex(f.get("from")), Double.parseDouble(f.get("snr")),
                    f.get("path").equals("direct") ? PATH_DIRECT : Integer.parseInt(f.get("path")),
                    Long.parseLong(f.get("timestamp")), text);
            case "no_more_messages" -> noMoreMessages();
            case "send_confirmed" -> sendConfirmed(Long.decode(f.get("ack")), Long.parseLong(f.get("round_trip_ms")));
            case "message_waiting" -> messageWaiting();
            case "path_updated" -> pathUpdated(hex(f.get("key")));
            default -> throw new IllegalArgumentException("the fake radio does not send " + name);
        };
    }

    /** RESP_CODE_OK (writeOKFrame, MyMesh.cpp:153). */
    static byte[] ok() {
        return new byte[] {RESP_CODE_OK};
    }

    /** RESP_CODE_ERR with an error code (writeErrFrame, MyMesh.cpp:158). */
    static byte[] error(int code) {
        return new byte[] {RESP_CODE_ERR, (byte) code};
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
    static byte[] selfInfo(SelfInfo s) {
        Out o = new Out();
        o.u8(RESP_CODE_SELF_INFO);
        o.u8(s.type());
        o.u8(s.txPower());
        o.u8(s.maxTxPower());
        o.raw(s.publicKey());
        o.degrees(s.lat());
        o.degrees(s.lon());
        o.u8(s.multiAcks());
        o.u8(s.advertLocPolicy());
        o.u8(s.telemetry());
        o.u8(s.manualAdd());
        o.u32(s.freqKhz());
        o.u32(s.bwHz());
        o.u8(s.sf());
        o.u8(s.cr());
        o.raw(s.name().getBytes(StandardCharsets.UTF_8)); // not terminated
        return o.bytes();
    }

    /** RESP_CODE_CONTACTS_START (MyMesh.cpp:1242-1246): the total number of contacts. */
    static byte[] contactsStart(int total) {
        Out o = new Out();
        o.u8(RESP_CODE_CONTACTS_START);
        o.u32(total);
        return o.bytes();
    }

    /** RESP_CODE_CONTACT (writeContactRespFrame, MyMesh.cpp:171-192). */
    static byte[] contact(String name, byte[] publicKey, int type, int flags, Route route, long lastAdvert,
                          double lat, double lon, long lastmod) {
        Out o = new Out();
        o.u8(RESP_CODE_CONTACT);
        o.raw(publicKey);
        o.u8(type);
        o.u8(flags);
        o.u8(route.outPathLen());
        byte[] path = new byte[MAX_PATH_SIZE];
        if (route.path() != null) {
            System.arraycopy(route.path(), 0, path, 0, route.path().length);
        }
        o.raw(path);
        o.fixed(name, 32);
        o.u32(lastAdvert);
        o.degrees(lat);
        o.degrees(lon);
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

    /** RESP_CODE_SENT: flood flag, expected ACK, estimated timeout (MyMesh.cpp:1156-1160). */
    static byte[] sent(boolean flood, long expectedAck, long timeoutMillis) {
        Out o = new Out();
        o.u8(RESP_CODE_SENT);
        o.u8(flood ? 1 : 0);
        o.u32(expectedAck);
        o.u32(timeoutMillis);
        return o.bytes();
    }

    /**
     * RESP_CODE_CONTACT_MSG_RECV_V3, as queued for the app (queueMessage, MyMesh.cpp:427-454): SNR × 4, two reserved
     * bytes, sender's 6-byte key prefix, path length (flood) or 0xff (direct), text type, timestamp, text.
     */
    static byte[] contactMessageV3(byte[] fromPrefix, double snr, int pathByte, long timestamp, String text) {
        Out o = new Out();
        o.u8(RESP_CODE_CONTACT_MSG_RECV_V3);
        o.u8((int) (snr * 4));
        o.u8(0);
        o.u8(0);
        o.raw(java.util.Arrays.copyOf(fromPrefix, 6));
        o.u8(pathByte);
        o.u8(TXT_TYPE_PLAIN);
        o.u32(timestamp);
        o.raw(text.getBytes(StandardCharsets.UTF_8));
        return o.bytes();
    }

    /** RESP_CODE_NO_MORE_MESSAGES (MyMesh.cpp:1412). */
    static byte[] noMoreMessages() {
        return new byte[] {RESP_CODE_NO_MORE_MESSAGES};
    }

    /** PUSH_CODE_SEND_CONFIRMED: ACK, round trip in ms (processAck, MyMesh.cpp:413-417). */
    static byte[] sendConfirmed(long ack, long roundTripMillis) {
        Out o = new Out();
        o.u8(PUSH_CODE_SEND_CONFIRMED);
        o.u32(ack);
        o.u32(roundTripMillis);
        return o.bytes();
    }

    /** PUSH_CODE_PATH_UPDATED: the contact's full key (onContactPathUpdated, MyMesh.cpp:396-400). */
    static byte[] pathUpdated(byte[] publicKey) {
        Out o = new Out();
        o.u8(PUSH_CODE_PATH_UPDATED);
        o.raw(publicKey);
        return o.bytes();
    }

    /** PUSH_CODE_ADVERT, an advert heard from a known contact: [80, key 32 B] (MyMesh.cpp:363-366). */
    static byte[] advert(byte[] publicKey) {
        Out o = new Out();
        o.u8(PUSH_CODE_ADVERT);
        o.raw(publicKey);
        return o.bytes();
    }

    /** PUSH_CODE_MSG_WAITING, the "tickle" after a message is queued (MyMesh.cpp:456-460). */
    static byte[] messageWaiting() {
        return new byte[] {(byte) PUSH_CODE_MSG_WAITING};
    }

    /** Table vocabulary: {@code unknown} or {@code <n> hops, <s>-byte hash}, with the route as hex or "-". */
    private static Route route(String path, String route) {
        if (path.equals("unknown")) {
            return Route.UNKNOWN;
        }
        String[] p = path.split("[ ,-]+"); // "2", "hops", "1", "byte", "hash"
        return new Route(Integer.parseInt(p[0]), Integer.parseInt(p[2]),
                route.equals("-") ? new byte[0] : hex(route));
    }

    private static int num(Map<String, String> f, String key) {
        return Integer.parseInt(f.get(key));
    }

    private static byte[] hex(String s) {
        return HexFormat.of().parseHex(s);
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

        /** Latitude or longitude as int32 micro-degrees (MyMesh.cpp:1080-1081). */
        void degrees(double d) {
            u32(Math.round(d * 1_000_000.0));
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
