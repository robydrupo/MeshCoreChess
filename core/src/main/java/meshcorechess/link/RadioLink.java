package meshcorechess.link;

/**
 * The connection to the companion radio: whole frames in both directions, no extra header (one BLE characteristic
 * value = one frame). The Bluetooth link and the test double both implement it; nothing above this interface knows
 * which one it talks to.
 */
public interface RadioLink {

    /** Opens the connection; the outcome and every frame from the radio arrive through {@code events}. */
    void open(Events events);

    /** Sends one frame to the radio. Only after {@link Events#opened()}. */
    void send(byte[] frame);

    /** What the link reports. Calls may come from any thread. */
    interface Events {

        void opened();

        void failed(Failure reason);

        void frame(byte[] frame);

        /** The open connection dropped; nothing more arrives through these events. */
        void closed();
    }

    /** Why the connection could not be opened. */
    enum Failure {
        /** The radio is connected to another app (a companion radio takes one client at a time). */
        BUSY,
        /** The radio was not found or did not answer. */
        NOT_FOUND
    }
}
