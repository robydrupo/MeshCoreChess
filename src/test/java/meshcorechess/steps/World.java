package meshcorechess.steps;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;

/** The state of one scenario: the simulated mesh, the player's radio and client. One per scenario. */
public final class World {

    /** Fictional start of every scenario: 2026-01-01 00:00:00 UTC. */
    static final long START_MILLIS = 1_767_225_600_000L;

    final VirtualScheduler scheduler = new VirtualScheduler(START_MILLIS);
    final SimulatedMesh mesh = new SimulatedMesh();
    FakeRadio radio;
    Client client;
}
