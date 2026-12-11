package meshcorechess.codec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.HexFormat;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import meshcorechess.companion.CompanionCodec;

/**
 * The client's companion codec against {@code specs/codec/frames.md} and {@code frames-local.md}, each row in the direction the client uses it:
 * app→radio rows are encoded from their meaning and must give the row's bytes; radio→app rows are decoded and must
 * give the row's meaning. Rows of frames the client does not use yet are reported as skipped.
 */
class CompanionCodecTableTest {

    /** Commands the client sends. */
    static final Set<String> COMMANDS = Set.of("app_start", "device_query", "get_contacts", "get_device_time",
            "sync_next_message", "send_text", "reset_path");
    /** Radio frames the client reads. */
    static final Set<String> RESPONSES = Set.of("ok", "error", "self_info", "device_info", "contacts_start",
            "contact", "end_of_contacts", "curr_time", "sent", "contact_message_v3", "no_more_messages",
            "advert", "path_updated", "send_confirmed", "message_waiting");

    @TestFactory
    Stream<DynamicTest> clientCodecMatchesTheTable() throws Exception {
        Stream<FrameTable.Row> rows = Stream.concat(FrameTable.read(FrameTable.FRAMES).rows().stream(),
                FrameTable.read(FrameTable.FRAMES_LOCAL).rows().stream());
        return rows.map(row ->
                DynamicTest.dynamicTest(row.direction() + ": " + row.caseName(), () -> {
                    if (row.direction().equals("app→radio")) {
                        assumeTrue(COMMANDS.contains(row.name()), "the client does not send " + row.name() + " yet");
                        byte[] encoded = CompanionCodec.encode(Meanings.command(row.name(), row.fields(), row.text()));
                        assertEquals(HexFormat.of().formatHex(row.bytes()), HexFormat.of().formatHex(encoded));
                    } else {
                        assumeTrue(RESPONSES.contains(row.name()), "the client does not read " + row.name() + " yet");
                        assertEquals(row.meaning(), Meanings.of(CompanionCodec.decode(row.bytes())));
                    }
                }));
    }
}
