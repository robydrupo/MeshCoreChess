package meshcorechess.fake;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * A packet on the simulated mesh. {@code path} holds 1-byte node hashes (the default path hash size): for a flood, the
 * hops it has been through so far (each repeater appends itself, Mesh.cpp:345-350); for a direct packet, the hops
 * still to go (each repeater removes itself, Mesh.cpp:334-341). {@code innerPath} is the route a PATH return carries.
 */
record MeshPacket(String kind, boolean flood, List<Byte> path, byte[] src, byte[] dest, long timestamp, int attempt,
        String text, byte[] ack, List<Byte> innerPath) {

    static MeshPacket dm(boolean flood, List<Byte> path, byte[] src, byte[] dest, long ts, int attempt, String text) {
        return new MeshPacket("DM", flood, path, src, dest, ts, attempt, text, null, List.of());
    }

    static MeshPacket ack(boolean flood, List<Byte> path, byte[] src, byte[] ack) {
        return new MeshPacket("ACK", flood, path, src, null, 0, 0, null, ack, List.of());
    }

    static MeshPacket pathReturn(boolean flood, List<Byte> path, byte[] src, byte[] dest, List<Byte> inner,
            byte[] ack) {
        return new MeshPacket("PATH", flood, path, src, dest, 0, 0, null, ack, inner);
    }

    MeshPacket withPath(List<Byte> newPath) {
        return new MeshPacket(kind, flood, List.copyOf(newPath), src, dest, timestamp, attempt, text, ack, innerPath);
    }

    /** The same for every copy of the packet whatever its path, like the firmware's packet hash (Packet.cpp). */
    String id() {
        HexFormat h = HexFormat.of();
        return kind + "/" + (src == null ? "" : h.formatHex(src)) + "/" + (dest == null ? "" : h.formatHex(dest)) + "/"
                + timestamp + "/" + attempt + "/" + text + "/" + (ack == null ? "" : h.formatHex(ack)) + "/"
                + innerPath;
    }

    String route() {
        return flood ? "flood" : "direct";
    }

    int bytes() {
        if (kind.equals("DM")) {
            return AirSize.dm(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length, attempt, path.size(), false);
        }
        if (kind.equals("ACK")) {
            return AirSize.ack(path.size(), false);
        }
        // with or without an ACK inside, a short path return is one cipher block
        return AirSize.pathReturn(innerPath.size(), path.size(), false);
    }

    static List<Byte> append(List<Byte> path, byte hash) {
        List<Byte> p = new ArrayList<>(path);
        p.add(hash);
        return p;
    }
}
