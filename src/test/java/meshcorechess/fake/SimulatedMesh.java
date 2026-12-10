package meshcorechess.fake;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The radio space between fake radios. Every radio hears every other one directly (neighbours); routes over
 * repeaters and floods come later (MES-8). Records every transmission in the air log, including packets that
 * nobody hears ({@link #dropNext}).
 */
public final class SimulatedMesh {

    private final List<AirPacket> airLog = new ArrayList<>();
    private final Map<String, FakeRadio> radios = new LinkedHashMap<>();
    private final List<String> drops = new ArrayList<>();

    void register(FakeRadio radio, byte[] publicKey) {
        radios.put(HexFormat.of().formatHex(publicKey), radio);
    }

    /** The radio with this public key, or null if none is on the mesh. */
    FakeRadio radio(byte[] publicKey) {
        return radios.get(HexFormat.of().formatHex(publicKey));
    }

    /** Puts a packet on air; returns whether it is heard. */
    boolean transmit(long nowMillis, String from, String kind, String route, int bytes) {
        airLog.add(new AirPacket(nowMillis, from, kind, route, bytes));
        return !drops.remove(from + " " + kind);
    }

    /** The next packet of this {@code kind} ("DM", "ACK") sent by {@code from} goes on air but nobody hears it. */
    public void dropNext(String from, String kind) {
        drops.add(from + " " + kind);
    }

    public List<AirPacket> airLog() {
        return List.copyOf(airLog);
    }
}
