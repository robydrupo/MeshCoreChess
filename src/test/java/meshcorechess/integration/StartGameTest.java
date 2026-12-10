package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.client.GameView;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.ScriptedPlayer;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.GameMessage.Colour;

/** Starting a game, real clients on neighbouring fake radios (protocol §8.1, MES-7). */
class StartGameTest {

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio roccaRadio;
    private FakeRadio colleRadio;

    @BeforeEach
    void neighbours() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        colleRadio = new FakeRadio("Colle", scheduler, mesh);
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
    }

    @Test
    void aNormalStartIsOneMessageAndOneAckEachWay() {
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();

        assertEquals(List.of("Rocca DM direct 22", "Colle ACK direct 8", "Colle DM direct 22", "Rocca ACK direct 8"),
                log());
        assertEquals(List.of(new GameView("Colle", Colour.WHITE, true)), rocca.games());
        assertEquals(List.of(new GameView("Rocca", Colour.BLACK, false)), colle.games());
    }

    @Test
    void aLostAcceptIsSentAgainWhenTheInviterNudges() {
        ScriptedPlayer rocca = new ScriptedPlayer(roccaRadio, scheduler, List.of("Colle"), (from, text) -> null);
        Client colle = client(colleRadio, 2);
        rocca.send("Colle", "~IKqwA");
        travel();
        for (int i = 0; i < 4; i++) {
            mesh.dropNext("Colle", "DM");
        }
        colle.accept("Rocca"); // the accept is lost on the way, all 4 attempts (§7.1)
        scheduler.advance(60_000);
        assertEquals(List.of(), rocca.received());

        rocca.send("Colle", "~iKqwA"); // the inviter's nudge: "please reply" (§7.4)
        travel();
        assertEquals(List.of("~AKqA"), rocca.received(), "the accept again");
        assertEquals(List.of(), colle.invites(), "no second dialog");
        assertEquals(1, colle.games().size());
    }

    @Test
    void theSameInviteTwiceIsOneDialog() {
        ScriptedPlayer rocca = new ScriptedPlayer(roccaRadio, scheduler, List.of("Colle"), (from, text) -> null);
        Client colle = client(colleRadio, 2);
        rocca.send("Colle", "~IKqwA");
        travel();
        rocca.send("Colle", "~IKqwA"); // a retry whose first attempt had arrived (new timestamp)
        travel();
        assertEquals(1, colle.invites().size());
        assertEquals(List.of(), rocca.received(), "a duplicate gets no answer (§6.1)");
    }

    @Test
    void anInviteForAGameTheOtherSideStillRunsIsAnsweredBusy() {
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();

        Client roccaAfresh = client(roccaRadio, 3); // Rocca's client lost the game (e.g. reinstalled)
        roccaAfresh.invite("Colle", Colour.WHITE);
        travel();
        assertTrue(roccaAfresh.notices().contains("Busy"), "Rocca sees " + roccaAfresh.notices());
        assertEquals(List.of(), colle.invites(), "Colle is not asked");
        assertEquals(1, colle.games().size(), "Colle's game goes on");
    }

    private Client client(FakeRadio radio, long seed) {
        Client c = new Client(radio.link(), scheduler, new Random(seed));
        c.connect();
        scheduler.runUntilIdle();
        return c;
    }

    private void travel() {
        scheduler.advance(10_000);
    }

    private List<String> log() {
        return mesh.airLog().stream().map(p -> p.from() + " " + p.kind() + " " + p.route() + " " + p.bytes()).toList();
    }
}
