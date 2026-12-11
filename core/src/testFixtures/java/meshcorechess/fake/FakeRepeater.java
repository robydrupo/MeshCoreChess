package meshcorechess.fake;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A repeater on the simulated mesh (simple_repeater, MeshCore 0ec90837), default settings: forwarding on, the
 * wildcard region allows unscoped floods (RegionMap.cpp:47-48, MyMesh.cpp:562-590). It forwards a packet once
 * (Mesh.cpp:89-104, 293): a flood with its hash appended, a direct packet when it is the next hop, without itself.
 * The firmware's random retransmit delay (Mesh.cpp:17-20) is zero here, so the mesh stays deterministic.
 */
public final class FakeRepeater implements SimulatedMesh.Node {

    /** MAX_PATH_SIZE (MeshCore.h). */
    private static final int MAX_PATH_SIZE = 64;

    private final String name;
    private final byte hash;
    private final VirtualScheduler scheduler;
    private final SimulatedMesh mesh;
    private final Set<String> seen = new HashSet<>();

    public FakeRepeater(String name, VirtualScheduler scheduler, SimulatedMesh mesh) {
        this.name = name;
        this.hash = FakeKeys.forName(name)[0];
        this.scheduler = scheduler;
        this.mesh = mesh;
        mesh.register(this);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public void hear(MeshPacket p) {
        if (p.flood()) {
            if (p.path().size() + 1 <= MAX_PATH_SIZE && seen.add(p.id())) {
                mesh.transmit(scheduler, this, p.withPath(MeshPacket.append(p.path(), hash)));
            }
        } else if (!p.path().isEmpty() && p.path().get(0) == hash && seen.add(p.id())) {
            mesh.transmit(scheduler, this, p.withPath(List.copyOf(p.path().subList(1, p.path().size()))));
        }
    }
}
