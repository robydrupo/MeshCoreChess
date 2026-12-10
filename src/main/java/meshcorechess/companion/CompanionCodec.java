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
    static final int CMD_GET_CONTACTS = 4;
    static final int CMD_GET_DEVICE_TIME = 5;
    static final int CMD_DEVICE_QUERY = 22;

    static final int RESP_CODE_OK = 0;
    static final int RESP_CODE_ERR = 1;
    static final int RESP_CODE_CONTACTS_START = 2;
    static final int RESP_CODE_CONTACT = 3;
    static final int RESP_CODE_END_OF_CONTACTS = 4;
    static final int RESP_CODE_SELF_INFO = 5;
    static final int RESP_CODE_CURR_TIME = 9;
    static final int RESP_CODE_DEVICE_INFO = 13;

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
            case RESP_CODE_CURR_TIME -> new Response.CurrTime(r.u32());
            case RESP_CODE_DEVICE_INFO -> new Response.DeviceInfo(r.u8(), r.u8() * 2, r.u8(), r.u32(),
                    r.string(12), r.string(40), r.string(20), r.optionalU8(), r.optionalU8());
            default -> new Response.Unknown(code);
        };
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

        void raw(byte[] bytes) {
            b.writeBytes(bytes);
        }

        byte[] bytes() {
            return b.toByteArray();
        }
    }
}
