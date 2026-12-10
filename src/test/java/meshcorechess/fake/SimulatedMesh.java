package meshcorechess.fake;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The radio space between fake radios and repeaters. Every node hears every other one, unless the two are out of
 * range or one has left the mesh. A transmission is heard by all nodes in range one airtime later; each decides what
 * to do with it, as the firmware does. Records every transmission in the air log, including packets that nobody
 * hears ({@link #dropNext}).
 */
public final class SimulatedMesh {

    /** A radio or repeater on the mesh. */
    interface Node {
        String name();

        void hear(MeshPacket packet);
    }

    private final List<AirPacket> airLog = new ArrayList<>();
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final Set<String> outOfRange = new HashSet<>();
    private final Set<String> removed = new HashSet<>();
    private final List<String> drops = new ArrayList<>();
    private final Map<String, Long> delays = new HashMap<>();

    void register(Node node) {
        nodes.put(node.name(), node);
    }

    /** Puts a packet on air: the nodes in range hear it one airtime later. */
    void transmit(VirtualScheduler scheduler, Node from, MeshPacket packet) {
        if (removed.contains(from.name())) {
            return;
        }
        airLog.add(new AirPacket(scheduler.nowMillis(), from.name(), packet.kind(), packet.route(), packet.bytes()));
        String key = from.name() + " " + packet.kind();
        if (drops.remove(key)) {
            return;
        }
        Long extra = delays.remove(key);
        long after = FakeRadio.AIRTIME_MILLIS + (extra == null ? 0 : extra);
        for (Node n : nodes.values()) {
            if (n != from && !outOfRange.contains(pair(from.name(), n.name()))) {
                scheduler.schedule(after, () -> {
                    if (!removed.contains(n.name())) {
                        n.hear(packet);
                    }
                });
            }
        }
    }

    /** The next packet of this {@code kind} ("DM", "ACK", "PATH") sent by {@code from} goes on air but nobody hears it. */
    public void dropNext(String from, String kind) {
        drops.add(from + " " + kind);
    }

    /** {@code a} and {@code b} cannot hear each other. */
    public void outOfRange(String a, String b) {
        outOfRange.add(pair(a, b));
        outOfRange.add(pair(b, a));
    }

    /** The node leaves the mesh: it hears and sends nothing any more. */
    public void remove(String name) {
        removed.add(name);
    }

    /** A node that left the mesh comes back. */
    public void restore(String name) {
        removed.remove(name);
    }

    /** The next packet of this kind sent by {@code from} is heard {@code millis} later than usual. */
    public void delayNext(String from, String kind, long millis) {
        delays.put(from + " " + kind, millis);
    }

    public List<AirPacket> airLog() {
        return List.copyOf(airLog);
    }

    private static String pair(String a, String b) {
        return a + "\n" + b;
    }
}
