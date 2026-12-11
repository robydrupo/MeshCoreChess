package meshcorechess.fake;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.BiFunction;

/**
 * A player without the chess client: the test decides what it answers. It fetches every message its radio queues
 * and answers each text with what the script returns (null = no answer). Stands in for clients that do not exist
 * yet, such as one that speaks another protocol version.
 */
public final class ScriptedPlayer {

    /** CONTACT_MSG_RECV_V3: text starts after code, snr, 2 reserved, prefix 6, path, type, timestamp 4 (MyMesh.cpp:427-450). */
    private static final int V3_TEXT_OFFSET = 16;

    private final VirtualScheduler scheduler;
    private final RawApp app;
    private final List<String> received = new ArrayList<>();
    private long lastTimestamp;

    /** {@code script} gets (sender name, text) and returns the answer, or null. */
    public ScriptedPlayer(FakeRadio radio, VirtualScheduler scheduler, List<String> contactNames,
            BiFunction<String, String, String> script) {
        this.scheduler = scheduler;
        this.app = new RawApp(radio);
        app.onFrame(f -> {
            int code = f[0] & 0xff;
            if (code == FakeFrames.PUSH_CODE_MSG_WAITING) {
                app.syncNext();
            } else if (code == FakeFrames.RESP_CODE_CONTACT_MSG_RECV_V3) {
                String from = nameOf(contactNames, java.util.Arrays.copyOfRange(f, 4, 10));
                String text = new String(f, V3_TEXT_OFFSET, f.length - V3_TEXT_OFFSET, StandardCharsets.UTF_8);
                received.add(text);
                String answer = script.apply(from, text);
                if (answer != null && from != null) {
                    send(from, answer);
                }
                app.syncNext();
            }
        });
    }

    /** Sends a text with a fresh timestamp. */
    public void send(String to, String text) {
        lastTimestamp = Math.max(scheduler.nowMillis() / 1000, lastTimestamp + 1);
        app.sendText(to, 0, lastTimestamp, text);
    }

    /** Every text received so far, in order. */
    public List<String> received() {
        return List.copyOf(received);
    }

    private static String nameOf(List<String> names, byte[] prefix) {
        for (String n : names) {
            if (HexFormat.of().formatHex(FakeKeys.forName(n)).startsWith(HexFormat.of().formatHex(prefix))) {
                return n;
            }
        }
        return null;
    }
}
