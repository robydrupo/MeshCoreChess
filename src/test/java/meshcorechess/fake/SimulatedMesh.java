package meshcorechess.fake;

import java.util.ArrayList;
import java.util.List;

/** The radio space between fake radios. Records every transmission in the air log. */
public final class SimulatedMesh {

    private final List<AirPacket> airLog = new ArrayList<>();

    public List<AirPacket> airLog() {
        return List.copyOf(airLog);
    }
}
