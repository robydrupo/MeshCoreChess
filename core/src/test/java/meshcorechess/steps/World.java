package meshcorechess.steps;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiFunction;

import meshcorechess.client.Client;
import meshcorechess.fake.ClientProcess;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.MemoryGameStore;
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

    /** Other nodes in a player's radio contacts, by player: node name to ADV_TYPE (MES-20). */
    final Map<String, Map<String, Integer>> otherNodes = new LinkedHashMap<>();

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
            otherNodes.getOrDefault(name, Map.of()).forEach(r::addNode);
            if (scripts.containsKey(name)) {
                scripted.put(name, new ScriptedPlayer(r, scheduler, List.of(names), scripts.get(name)));
            } else {
                Random random = gameIds.containsKey(name) ? new FixedRandom(gameIds.get(name))
                        : new Random(name.hashCode());
                stores.put(name, new MemoryGameStore());
                players.put(name, new Player(name, r, startClient(name, r, random)));
            }
        }
        players.values().forEach(p -> p.client().connect());
        scheduler.runUntilIdle();
    }

    /** Each player's saved games (they outlive the client) and the client's process, by name (MES-15). */
    final Map<String, MemoryGameStore> stores = new LinkedHashMap<>();
    final Map<String, ClientProcess> processes = new LinkedHashMap<>();
    /** Every log line of every client in the scenario. */
    final List<String> logLines = new java.util.ArrayList<>();
    /** Each player's own log lines (MES-19). */
    final Map<String, List<String>> logs = new LinkedHashMap<>();

    private Client startClient(String name, FakeRadio radio, Random random) {
        ClientProcess process = new ClientProcess(scheduler, radio.link());
        processes.put(name, process);
        List<String> own = logs.computeIfAbsent(name, n -> new java.util.ArrayList<>());
        return new Client(process.link(), process.scheduler(), random, stores.get(name), line -> {
            logLines.add(line);
            own.add(line);
        });
    }

    /** The player's client stops at once (closed or crashed); nothing it had not handed over reaches the radio. */
    void stopClient(String name) {
        processes.get(name).kill();
    }

    /** A new client for the player, on the same radio and saved games; it connects. */
    void startClientAgain(String name) {
        Player old = players.get(name);
        Client c = startClient(name, old.radio(), new Random(name.hashCode() + 1));
        players.put(name, new Player(name, old.radio(), c));
        c.connect();
        letMessagesTravel();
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
