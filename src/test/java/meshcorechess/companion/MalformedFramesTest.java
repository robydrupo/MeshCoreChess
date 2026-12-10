package meshcorechess.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

/** Frames from the radio that are empty, too short, too long or unknown never crash the codec. */
class MalformedFramesTest {

    @Test
    void anEmptyFrameIsRejected() {
        assertThrows(FrameException.class, () -> CompanionCodec.decode(new byte[0]));
    }

    @Test
    void aFrameLongerThanTheFirmwareMaximumIsRejected() {
        byte[] f = new byte[CompanionCodec.MAX_FRAME_SIZE + 1];
        f[0] = (byte) CompanionCodec.RESP_CODE_CURR_TIME;
        assertThrows(FrameException.class, () -> CompanionCodec.decode(f));
    }

    @Test
    void aTruncatedFrameIsRejected() {
        byte[] sent = {6, 1, 0x78, 0x56, 0x34, 0x12, (byte) 0xe0, 0x2e, 0, 0}; // SENT row of frames.md
        for (int len = 1; len < sent.length; len++) {
            byte[] cut = Arrays.copyOf(sent, len);
            assertThrows(FrameException.class, () -> CompanionCodec.decode(cut), len + " bytes");
        }
    }

    @Test
    void aContactWhosePathIsLongerThanThePathFieldIsRejected() {
        byte[] f = new byte[1 + 32 + 3 + 64 + 32 + 16];
        f[0] = (byte) CompanionCodec.RESP_CODE_CONTACT;
        f[1 + 32 + 2] = (byte) ((2 << 6) | 63); // 63 hops of 3-byte IDs = 189 bytes
        assertThrows(FrameException.class, () -> CompanionCodec.decode(f));
    }

    @Test
    void anUnknownFrameIsReportedNotRejected() {
        assertEquals(new Response.Unknown(0x55), CompanionCodec.decode(new byte[] {0x55, 1, 2}));
    }

    @Test
    void deviceInfoFromOlderFirmwareHasNoRepeatOrPathHashMode() {
        byte[] f = new byte[1 + 3 + 4 + 12 + 40 + 20]; // before v9: no repeat, no path_hash_mode
        f[0] = (byte) CompanionCodec.RESP_CODE_DEVICE_INFO;
        f[1] = 8;
        Response.DeviceInfo d = (Response.DeviceInfo) CompanionCodec.decode(f);
        assertEquals(-1, d.repeat());
        assertEquals(-1, d.pathHashMode());
    }

    @Test
    void textThatDoesNotFitAMessageIsNotEncoded() {
        byte[] to = {1, 2, 3, 4, 5, 6};
        assertThrows(IllegalArgumentException.class,
                () -> CompanionCodec.encode(new Command.SendText(to, 0, 0, 0, "x".repeat(161))));
        assertThrows(IllegalArgumentException.class,
                () -> CompanionCodec.encode(new Command.SendText(to, 0, 0, 0, "a\0b")));
    }
}
