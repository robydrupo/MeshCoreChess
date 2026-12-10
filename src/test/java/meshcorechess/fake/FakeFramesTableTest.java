package meshcorechess.fake;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import meshcorechess.codec.FrameTable;

/**
 * The fake radio builds its frames like the firmware: for every radio→app row of {@code specs/codec/frames.md}
 * that the fake can send, building the frame from the row's meaning gives exactly the row's bytes.
 */
class FakeFramesTableTest {

    /** The radio→app frames the fake radio sends so far. */
    private static final Set<String> FAKE_SENDS = Set.of(
            "ok", "error", "self_info", "device_info", "contacts_start", "contact", "end_of_contacts", "curr_time",
            "sent", "contact_message_v3", "no_more_messages", "send_confirmed", "message_waiting", "path_updated");

    @TestFactory
    Stream<DynamicTest> fakeFramesMatchTheTable() throws Exception {
        List<FrameTable.Row> rows = FrameTable.read(FrameTable.FRAMES).rows().stream()
                .filter(r -> r.direction().equals("radio→app") && FAKE_SENDS.contains(r.name()))
                .toList();
        return rows.stream().map(row -> DynamicTest.dynamicTest(row.caseName(), () ->
                assertEquals(HexFormat.of().formatHex(row.bytes()),
                        HexFormat.of().formatHex(FakeFrames.fromMeaning(row.name(), row.fields(), row.text())))));
    }
}
