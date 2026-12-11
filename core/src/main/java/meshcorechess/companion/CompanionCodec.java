package meshcorechess.companion;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Encodes commands and decodes radio frames (https://docs.meshcore.io/companion_protocol/; firmware
 * {@code examples/companion_radio/MyMesh.cpp} at MeshCore commit 0ec90837). Integers are little-endian.
 */
public final class CompanionCodec {

    /** Largest frame either side sends (src/helpers/BaseSerialInterface.h:5). */
    public static final int MAX_FRAME_SIZE = 176;

    static final int CMD_APP_START = 1;
    static final int CMD_SEND_TXT_MSG = 2;
    static final int CMD_GET_CONTACTS = 4;
    static final int CMD_GET_DEVICE_TIME = 5;
    static final int CMD_SYNC_NEXT_MESSAGE = 10;
    static final int CMD_RESET_PATH = 13;
    static final int CMD_DEVICE_QUERY = 22;

    static final int RESP_CODE_OK = 0;
    static final int RESP_CODE_ERR = 1;
    static final int RESP_CODE_CONTACTS_START = 2;
    static final int RESP_CODE_CONTACT = 3;
    static final int RESP_CODE_END_OF_CONTACTS = 4;
    static final int RESP_CODE_SELF_INFO = 5;
    static final int RESP_CODE_SENT = 6;
    static final int RESP_CODE_CURR_TIME = 9;
    static final int RESP_CODE_NO_MORE_MESSAGES = 10;
    static final int RESP_CODE_DEVICE_INFO = 13;
    static final int RESP_CODE_CONTACT_MSG_RECV_V3 = 16;

    static final int PUSH_CODE_ADVERT = 0x80;
    static final int PUSH_CODE_PATH_UPDATED = 0x81;
    static final int PUSH_CODE_SEND_CONFIRMED = 0x82;
    static final int PUSH_CODE_MSG_WAITING = 0x83;

    /** Longest message text (MAX_TEXT_LEN, src/helpers/BaseChatMesh.h:8). */
    public static final int MAX_TEXT_LEN = 160;

    private static final java.util.Map<Integer, String> TO_RADIO = java.util.Map.of(CMD_APP_START, "APP_START",
            CMD_SEND_TXT_MSG, "SEND_TXT_MSG", CMD_GET_CONTACTS, "GET_CONTACTS", CMD_GET_DEVICE_TIME,
            "GET_DEVICE_TIME", CMD_SYNC_NEXT_MESSAGE, "SYNC_NEXT_MESSAGE", CMD_RESET_PATH, "RESET_PATH",
            CMD_DEVICE_QUERY, "DEVICE_QUERY");
    private static final java.util.Map<Integer, String> FROM_RADIO = java.util.Map.ofEntries(
            java.util.Map.entry(RESP_CODE_OK, "OK"), java.util.Map.entry(RESP_CODE_ERR, "ERR"),
            java.util.Map.entry(RESP_CODE_CONTACTS_START, "CONTACTS_START"),
            java.util.Map.entry(RESP_CODE_CONTACT, "CONTACT"),
            java.util.Map.entry(RESP_CODE_END_OF_CONTACTS, "END_OF_CONTACTS"),
            java.util.Map.entry(RESP_CODE_SELF_INFO, "SELF_INFO"), java.util.Map.entry(RESP_CODE_SENT, "SENT"),
            java.util.Map.entry(RESP_CODE_CURR_TIME, "CURR_TIME"),
            java.util.Map.entry(RESP_CODE_NO_MORE_MESSAGES, "NO_MORE_MESSAGES"),
            java.util.Map.entry(RESP_CODE_DEVICE_INFO, "DEVICE_INFO"),
            java.util.Map.entry(RESP_CODE_CONTACT_MSG_RECV_V3, "CONTACT_MSG_RECV_V3"),
            java.util.Map.entry(PUSH_CODE_ADVERT, "ADVERT"), java.util.Map.entry(PUSH_CODE_PATH_UPDATED,
                    "PATH_UPDATED"), java.util.Map.entry(PUSH_CODE_SEND_CONFIRMED, "SEND_CONFIRMED"),
            java.util.Map.entry(PUSH_CODE_MSG_WAITING, "MSG_WAITING"));

    /** Frame names for the log: the firmware's name of the code, or "code N" for one this client does not use. */
    public static String commandName(byte[] frame) {
        return frame.length == 0 ? "empty frame" : TO_RADIO.getOrDefault(frame[0] & 0xff, "code " + (frame[0] & 0xff));
    }

    public static String replyName(byte[] frame) {
        return frame.length == 0 ? "empty frame"
                : FROM_RADIO.getOrDefault(frame[0] & 0xff, "code " + (frame[0] & 0xff));
    }
    /** TXT_TYPE_SIGNED_PLAIN: the text is preceded by a 4-byte sender prefix (MyMesh.cpp:428-466). */
    private static final int TXT_TYPE_SIGNED_PLAIN = 2;
    private static final int KEY_PREFIX_SIZE = 6;

    private static final int PUB_KEY_SIZE = 32;
    private static final int MAX_PATH_SIZE = 64;

    private CompanionCodec() {
    }

    public static byte[] encode(Command command) {
        Writer w = new Writer();
        if (command instanceof Command.AppStart a) {
            w.u8(CMD_APP_START);
            w.raw(new byte[7]); // reserved (MyMesh.cpp:1067)
            w.raw(a.appName().getBytes(StandardCharsets.UTF_8));
        } else if (command instanceof Command.SendText t) {
            // MyMesh.cpp:1117-1131: type, attempt, timestamp, 6-byte key prefix, text (not terminated)
            byte[] text = t.text().getBytes(StandardCharsets.UTF_8);
            if (text.length > MAX_TEXT_LEN || t.text().indexOf('\0') >= 0) {
                throw new IllegalArgumentException("text must be at most " + MAX_TEXT_LEN + " bytes, without NUL");
            }
            if (t.toPrefix().length != KEY_PREFIX_SIZE) {
                throw new IllegalArgumentException("key prefix must be " + KEY_PREFIX_SIZE + " bytes");
            }
            w.u8(CMD_SEND_TXT_MSG);
            w.u8(t.textType());
            w.u8(t.attempt());
            w.u32(t.timestamp());
            w.raw(t.toPrefix());
            w.raw(text);
        } else if (command instanceof Command.ResetPath p) {
            // MyMesh.cpp:1308-1313: the contact's full 32-byte key
            if (p.publicKey().length != PUB_KEY_SIZE) {
                throw new IllegalArgumentException("public key must be " + PUB_KEY_SIZE + " bytes");
            }
            w.u8(CMD_RESET_PATH);
            w.raw(p.publicKey());
        } else if (command instanceof Command.SyncNextMessage) {
            w.u8(CMD_SYNC_NEXT_MESSAGE);
        } else if (command instanceof Command.GetContacts) {
            w.u8(CMD_GET_CONTACTS);
        } else if (command instanceof Command.GetDeviceTime) {
            w.u8(CMD_GET_DEVICE_TIME);
        } else if (command instanceof Command.DeviceQuery q) {
            w.u8(CMD_DEVICE_QUERY);
            w.u8(q.appVersion());
        } else {
            throw new IllegalArgumentException("cannot encode " + command.getClass().getSimpleName() + " yet");
        }
        return w.bytes();
    }

    /** Decodes a frame from the radio; throws {@link FrameException} if it is malformed. */
    public static Response decode(byte[] frame) {
        if (frame.length == 0 || frame.length > MAX_FRAME_SIZE) {
            throw new FrameException("frame of " + frame.length + " bytes");
        }
        Reader r = new Reader(frame);
        int code = r.u8();
        return switch (code) {
            case RESP_CODE_OK -> new Response.Ok();
            case RESP_CODE_ERR -> new Response.Error(r.u8());
            case RESP_CODE_CONTACTS_START -> new Response.ContactsStart(r.u32());
            case RESP_CODE_CONTACT -> contact(r);
            case RESP_CODE_END_OF_CONTACTS -> new Response.EndOfContacts(r.u32());
            case RESP_CODE_SELF_INFO -> new Response.SelfInfo(r.u8(), r.u8(), r.u8(), r.bytes(PUB_KEY_SIZE),
                    r.i32(), r.i32(), r.u8(), r.u8(), r.u8(), r.u8(), r.u32(), r.u32(), r.u8(), r.u8(), r.rest());
            case RESP_CODE_SENT -> new Response.Sent(r.u8() == 1, r.u32(), r.u32());
            case RESP_CODE_CURR_TIME -> new Response.CurrTime(r.u32());
            case RESP_CODE_NO_MORE_MESSAGES -> new Response.NoMoreMessages();
            case RESP_CODE_CONTACT_MSG_RECV_V3 -> contactMessage(r);
            case RESP_CODE_DEVICE_INFO -> new Response.DeviceInfo(r.u8(), r.u8() * 2, r.u8(), r.u32(),
                    r.string(12), r.string(40), r.string(20), r.optionalU8(), r.optionalU8());
            case PUSH_CODE_ADVERT -> new Response.Advert(r.bytes(PUB_KEY_SIZE)); // MyMesh.cpp:363-366
            case PUSH_CODE_PATH_UPDATED -> new Response.PathUpdated(r.bytes(PUB_KEY_SIZE)); // MyMesh.cpp:397
            case PUSH_CODE_SEND_CONFIRMED -> new Response.SendConfirmed(r.u32(), r.u32()); // MyMesh.cpp:412-416
            case PUSH_CODE_MSG_WAITING -> new Response.MessageWaiting(); // MyMesh.cpp:453-456
            default -> new Response.Unknown(code);
        };
    }

    /**
     * RESP_CODE_CONTACT_MSG_RECV_V3 (queueMessage, MyMesh.cpp:428-466): SNR × 4, 2 reserved bytes, sender's 6-byte
     * key prefix, path_len (0xff = arrived direct; no path bytes follow), text type, timestamp, then for signed text
     * a 4-byte prefix, then the text.
     */
    private static Response.ContactMessage contactMessage(Reader r) {
        int snr = (byte) r.u8();
        r.bytes(2);
        byte[] from = r.bytes(KEY_PREFIX_SIZE);
        Route route = Route.of(r.u8(), new byte[0]);
        int type = r.u8();
        long timestamp = r.u32();
        if (type == TXT_TYPE_SIGNED_PLAIN) {
            r.bytes(4);
        }
        return new Response.ContactMessage(from, snr, route, type, timestamp, r.rest());
    }

    /** writeContactRespFrame (MyMesh.cpp:171-192): the path field is always 64 bytes, of which path_len are used. */
    private static Response.ContactInfo contact(Reader r) {
        byte[] key = r.bytes(PUB_KEY_SIZE);
        int type = r.u8();
        int flags = r.u8();
        int pathLen = r.u8();
        byte[] pathField = r.bytes(MAX_PATH_SIZE);
        Route route = Route.of(pathLen, new byte[0]);
        if (route.known()) {
            if (route.byteLength() > MAX_PATH_SIZE) {
                throw new FrameException("contact path of " + route.byteLength() + " bytes");
            }
            route = Route.of(pathLen, Arrays.copyOf(pathField, route.byteLength()));
        }
        return new Response.ContactInfo(key, type, flags, route, r.string(32), r.u32(), r.i32(), r.i32(), r.u32());
    }

    private static final class Reader {
        private final byte[] f;
        private int i;

        Reader(byte[] f) {
            this.f = f;
        }

        private void need(int n) {
            if (i + n > f.length) {
                throw new FrameException("frame 0x" + Integer.toHexString(f[0] & 0xff) + " too short: "
                        + f.length + " bytes");
            }
        }

        int u8() {
            need(1);
            return f[i++] & 0xff;
        }

        /** A byte the firmware added in a later version: -1 when the frame ends before it. */
        int optionalU8() {
            return i < f.length ? u8() : -1;
        }

        long u32() {
            need(4);
            long v = 0;
            for (int k = 0; k < 4; k++) {
                v |= (long) (f[i++] & 0xff) << (8 * k);
            }
            return v;
        }

        int i32() {
            return (int) u32();
        }

        byte[] bytes(int n) {
            need(n);
            byte[] b = Arrays.copyOfRange(f, i, i + n);
            i += n;
            return b;
        }

        /** A fixed-size, zero-padded string field. */
        String string(int size) {
            byte[] field = bytes(size);
            int end = 0;
            while (end < size && field[end] != 0) {
                end++;
            }
            return new String(field, 0, end, StandardCharsets.UTF_8);
        }

        /** The rest of the frame as text (not terminated). */
        String rest() {
            String s = new String(f, i, f.length - i, StandardCharsets.UTF_8);
            i = f.length;
            return s;
        }
    }

    private static final class Writer {
        private final ByteArrayOutputStream b = new ByteArrayOutputStream();

        void u8(int v) {
            b.write(v & 0xff);
        }

        void u32(long v) {
            for (int k = 0; k < 4; k++) {
                b.write((int) (v >>> (8 * k)) & 0xff);
            }
        }

        void raw(byte[] bytes) {
            b.write(bytes, 0, bytes.length);
        }

        byte[] bytes() {
            return b.toByteArray();
        }
    }
}
