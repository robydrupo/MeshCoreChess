package meshcorechess.fake;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import meshcorechess.link.RadioLink;

/**
 * A minimal app for testing the fakes and for scripted players: it writes companion commands byte by byte (layouts
 * from MyMesh.cpp, independent of the client's codec) and keeps every frame the radio sends back, as hex.
 */
public final class RawApp implements RadioLink.Events {

    private final RadioLink link;
    private final List<String> frames = new ArrayList<>();
    private java.util.function.Consumer<byte[]> listener = f -> { };

    public RawApp(FakeRadio radio) {
        this.link = radio.link();
        link.open(this);
    }

    /** CMD_SEND_TXT_MSG: [02, txt_type 0, attempt, timestamp u32 LE, key prefix 6, text] (MyMesh.cpp:1121-1131). */
    public void sendText(String to, int attempt, long timestamp, String text) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(2);
        b.write(0);
        b.write(attempt);
        for (int i = 0; i < 4; i++) {
            b.write((int) (timestamp >>> (8 * i)) & 0xff);
        }
        b.writeBytes(Arrays.copyOf(FakeKeys.forName(to), 6));
        b.writeBytes(text.getBytes(StandardCharsets.UTF_8));
        link.send(b.toByteArray());
    }

    /** CMD_RESET_PATH: [13, full public key 32] (MyMesh.cpp:1308-1318). */
    public void resetPath(String contact) {
        byte[] f = new byte[33];
        f[0] = 13;
        System.arraycopy(FakeKeys.forName(contact), 0, f, 1, 32);
        link.send(f);
    }

    /** CMD_SYNC_NEXT_MESSAGE (MyMesh.cpp:1406). */
    public void syncNext() {
        link.send(new byte[] {10});
    }

    /** Every frame received from the radio so far, as hex. */
    public List<String> frames() {
        return List.copyOf(frames);
    }

    /** Called with every frame the radio sends, after it is recorded. */
    public void onFrame(java.util.function.Consumer<byte[]> listener) {
        this.listener = listener;
    }

    public void clear() {
        frames.clear();
    }

    @Override
    public void opened() {
    }

    @Override
    public void failed(RadioLink.Failure reason) {
        throw new IllegalStateException("fake radio refused the raw app: " + reason);
    }

    @Override
    public void frame(byte[] frame) {
        frames.add(HexFormat.of().formatHex(frame));
        listener.accept(frame);
    }

    @Override
    public void closed() {
        // a raw app in tests does not reconnect
    }
}
