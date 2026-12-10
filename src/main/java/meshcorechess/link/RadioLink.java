package meshcorechess.link;

import java.util.function.Consumer;

/**
 * The connection to the companion radio: whole frames in both directions, no extra header (one BLE characteristic
 * value = one frame). The Bluetooth link and the test double both implement it; nothing above this interface knows
 * which one it talks to.
 */
public interface RadioLink {

    /** Sends one frame to the radio. */
    void send(byte[] frame);

    /** Sets who receives the frames coming from the radio. */
    void onFrame(Consumer<byte[]> listener);
}
