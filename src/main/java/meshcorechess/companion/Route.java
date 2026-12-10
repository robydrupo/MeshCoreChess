package meshcorechess.companion;

/**
 * A path through the mesh as the radio reports it: a hop count, the size of each hop's ID (1, 2 or 3 bytes) and the
 * IDs. On the wire this is one {@code path_len} byte (hop count in the low 6 bits, ID size − 1 in the top 2) and the
 * ID bytes (Mesh.cpp:167-169; knowledge/paths.md). 0xff means "no known path" for a contact, "arrived direct" for a
 * message.
 */
public record Route(boolean known, int hops, int idSize, byte[] ids) {

    public static final int UNKNOWN_LEN = 0xff;

    public static final Route UNKNOWN = new Route(false, 0, 0, new byte[0]);

    public static Route of(int pathLen, byte[] idBytes) {
        if (pathLen == UNKNOWN_LEN) {
            return UNKNOWN;
        }
        return new Route(true, pathLen & 63, (pathLen >> 6) + 1, idBytes);
    }

    public int pathLen() {
        return known ? ((idSize - 1) << 6) | hops : UNKNOWN_LEN;
    }

    public int byteLength() {
        return hops * idSize;
    }
}
