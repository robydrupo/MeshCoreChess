package meshcorechess.fake;

/** One transmission on the simulated mesh, as the air log records it. */
public record AirPacket(long timeMillis, String from, String kind, String route, int bytes) {
}
