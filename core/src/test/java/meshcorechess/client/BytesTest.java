package meshcorechess.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The byte helpers core uses in place of Java 9-17 library methods that Android 8 lacks (MES-22): they must answer
 * exactly as HexFormat, Arrays.equals and Arrays.compareUnsigned did.
 */
class BytesTest {

    private static final byte[] KEY = {0x00, 0x1f, (byte) 0xa0, (byte) 0xff, 0x7f, (byte) 0x80, 0x42};

    @Test
    void hexIsLowerCaseTwoDigitsAByte() {
        assertEquals("001fa0ff7f8042", Bytes.hex(KEY));
        assertEquals("", Bytes.hex(new byte[0]));
    }

    @Test
    void hexOfARange() {
        assertEquals("001fa0ff7f80", Bytes.hex(KEY, 0, 6));
        assertEquals("a0ff", Bytes.hex(KEY, 2, 4));
    }

    @Test
    void parseHexReadsBothCases() {
        assertArrayEquals(KEY, Bytes.parseHex("001fa0ff7f8042"));
        assertArrayEquals(KEY, Bytes.parseHex("001FA0FF7F8042"));
        assertArrayEquals(new byte[0], Bytes.parseHex(""));
    }

    @Test
    void parseHexRefusesWhatIsNotHex() {
        assertThrows(IllegalArgumentException.class, () -> Bytes.parseHex("abc"));
        assertThrows(IllegalArgumentException.class, () -> Bytes.parseHex("zz"));
        assertThrows(IllegalArgumentException.class, () -> Bytes.parseHex("0g"));
    }

    @Test
    void equalRangesCompareLengthAndContent() {
        byte[] other = {0x55, 0x00, 0x1f, (byte) 0xa0, (byte) 0xff, 0x7f, (byte) 0x80};
        assertTrue(Bytes.equal(KEY, 0, 6, other, 1, 7));
        assertFalse(Bytes.equal(KEY, 0, 6, other, 0, 6));
        assertFalse(Bytes.equal(KEY, 0, 5, other, 1, 7), "different lengths");
        assertTrue(Bytes.equal(KEY, 3, 3, other, 0, 0), "two empty ranges");
    }

    @Test
    void equalRangesRefuseRangesOutsideTheArray() {
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> Bytes.equal(KEY, 0, 6, new byte[3], 0, 6));
    }

    @Test
    void compareUnsignedTreatsBytesAsZeroTo255() {
        assertTrue(Bytes.compareUnsigned(new byte[] {0x7f}, new byte[] {(byte) 0x80}) < 0, "0x7f < 0x80");
        assertTrue(Bytes.compareUnsigned(new byte[] {(byte) 0xff}, new byte[] {0x00}) > 0, "0xff > 0x00");
        assertEquals(0, Bytes.compareUnsigned(KEY, KEY.clone()));
    }

    @Test
    void compareUnsignedFirstDifferenceDecidesThenLength() {
        assertTrue(Bytes.compareUnsigned(new byte[] {1, 2, 9}, new byte[] {1, 3}) < 0);
        assertTrue(Bytes.compareUnsigned(new byte[] {1, 2}, new byte[] {1, 2, 0}) < 0, "a prefix comes first");
        assertTrue(Bytes.compareUnsigned(new byte[] {1, 2, 0}, new byte[] {1, 2}) > 0);
    }

    @Test
    void compareUnsignedOfRanges() {
        byte[] a = {9, 9, 0x10, (byte) 0x90};
        byte[] b = {0x10, (byte) 0x80, 0};
        assertTrue(Bytes.compareUnsigned(a, 2, 4, b, 0, 2) > 0, "0x90 > 0x80");
        assertEquals(0, Bytes.compareUnsigned(a, 2, 3, b, 0, 1));
    }
}
