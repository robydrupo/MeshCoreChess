package meshcorechess.steps;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiFunction;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.ScriptedPlayer;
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

    /** Players played by a script instead of the client: name → (sender, text) → answer or null. */
    final Map<String, BiFunction<String, String, String>> scripts = new LinkedHashMap<>();
    final Map<String, ScriptedPlayer> scripted = new LinkedHashMap<>();

    /** Game IDs a player's client will draw, in order (digit values), instead of random ones. */
    final Map<String, int[]> gameIds = new LinkedHashMap<>();

    /** Where the air log stood when the step under test started. */
    int airMark;

    /** A copy of the next message is to be lost on air ("the next message from X will be lost"). */
    boolean copyLost;

    /** Contacts left out of a radio: "Rocca>Colle" = Rocca's radio does not have Colle. */
    final java.util.Set<String> missingContacts = new java.util.HashSet<>();

    /** Players of a game scenario, by name. */
    final Map<String, Player> players = new LinkedHashMap<>();

    /**
     * Creates players whose radios are neighbours and have each other as contacts, then connects their clients.
     * Each client draws game IDs from its own seeded random source, so every run is the same.
     */
    void players(String... names) {
        if (!players.isEmpty()) {
            return;
        }
        for (String name : names) {
            FakeRadio r = new FakeRadio(name, scheduler, mesh);
            for (String other : names) {
                if (!other.equals(name) && !missingContacts.contains(name + ">" + other)) {
                    r.addNeighbour(other);
                }
            }
            if (scripts.containsKey(name)) {
                scripted.put(name, new ScriptedPlayer(r, scheduler, List.of(names), scripts.get(name)));
            } else {
                Random random = gameIds.containsKey(name) ? new FixedRandom(gameIds.get(name))
                        : new Random(name.hashCode());
                players.put(name, new Player(name, r, new Client(r.link(), scheduler, random)));
            }
        }
        players.values().forEach(p -> p.client().connect());
        scheduler.runUntilIdle();
    }

    Player player(String name) {
        players("Rocca", "Colle");
        Player p = players.get(name);
        if (p == null && scripted.containsKey(name)) {
            throw new IllegalArgumentException(name + " is scripted in this scenario: it has no client");
        }
        if (p == null) {
            throw new IllegalArgumentException("no player " + name + " in this scenario");
        }
        return p;
    }

    /** Lets messages travel: 10 virtual seconds (a direct message and its ACK take well under 1 s). */
    void letMessagesTravel() {
        scheduler.advance(10_000);
    }
}
