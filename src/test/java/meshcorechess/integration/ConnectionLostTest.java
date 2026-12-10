package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.client.MoveState;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.GameMessage.Colour;

/** The Bluetooth link to the radio drops (protocol §7.5, MES-14). The radios are neighbours. */
class ConnectionLostTest {

    private static final int E2 = 12, E4 = 28;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio roccaRadio;
    private Client rocca;
    private Client colle;

    @BeforeEach
    void playing() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        FakeRadio colleRadio = new FakeRadio("Colle", scheduler, mesh);
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
        rocca = client(roccaRadio, 1);
        colle = client(colleRadio, 2);
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();
    }

    @Test
    void aDeliveredPushLostDuringTheDropIsMadeUpByTheNextAttempt() {
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        scheduler.runUntilIdle(); // the radio answered SENT; the move is on air
        roccaRadio.linkDown(); // Colle's ACK arrives while the link is down: SEND_CONFIRMED is not queued
        scheduler.advance(10_000);
        roccaRadio.linkBack();
        scheduler.advance(60_000);
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
        assertEquals(List.of(0, 1), moveAttempts(), "est_timeout passed during the drop: a new attempt");
        assertEquals("e2-e4", colle.lastMove("Rocca"));
        assertTrue(colle.games().get(0).yourTurn(), "applied once");
    }

    @Test
    void aSendWhoseReplyWasLostGoesAgainAsTheSameAttempt() {
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        roccaRadio.dropLink(); // after the radio takes the command, before its reply arrives
        travel();
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
        assertEquals(List.of(0, 0), moveAttempts(), "a reconnect does not use up an attempt (owner's choice)");
        List<byte[]> moves = moveFrames();
        assertNotEquals(HexFormat.of().formatHex(moves.get(0), 3, 7), HexFormat.of().formatHex(moves.get(1), 3, 7),
                "a fresh timestamp");
    }

    @Test
    void reconnectingIsTheHandshakeAgainWithNothingOnAir() {
        int frames = roccaRadio.framesFromApp().size();
        int air = mesh.airLog().size();
        roccaRadio.dropLink();
        travel();
        assertEquals("Connected", rocca.status());
        assertEquals(List.of("16", "01", "04", "05", "0a"), roccaRadio.framesFromApp()
                .subList(frames, roccaRadio.framesFromApp().size()).stream()
                .map(f -> HexFormat.of().formatHex(f, 0, 1)).toList(), "DEVICE_QUERY ... SYNC_NEXT_MESSAGE");
        assertEquals(air, mesh.airLog().size(), "nothing on air");
    }

    @Test
    void reconnectAttemptsBackOffUpToAMinuteForever() {
        int before = roccaRadio.connectionAttempts();
        roccaRadio.linkDown();
        scheduler.advance(10 * 60_000);
        assertEquals("Reconnecting", rocca.status());
        List<Long> times = roccaRadio.connectionAttemptTimes();
        List<Long> gaps = new java.util.ArrayList<>();
        for (int i = before + 1; i < times.size(); i++) {
            gaps.add(times.get(i) - times.get(i - 1));
        }
        assertEquals(List.of(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L), gaps.subList(0, 7));
        assertTrue(gaps.subList(7, gaps.size()).stream().allMatch(g -> g == 60_000L), "every minute after that");
        roccaRadio.linkBack();
        scheduler.advance(60_000);
        assertEquals("Connected", rocca.status());
    }

    @Test
    void afterALongOutageTheNextDropIsRetriedAfterOneSecondAgain() {
        roccaRadio.linkDown();
        scheduler.advance(10 * 60_000);
        roccaRadio.linkBack();
        scheduler.advance(60_000);
        assertEquals("Connected", rocca.status());
        roccaRadio.dropLink();
        scheduler.advance(1_000);
        assertEquals("Connected", rocca.status(), "the first attempt is 1 s after the drop");
    }

    /** The attempt byte of each CMD_SEND_TXT_MSG carrying the move (MyMesh.cpp:1121-1129). */
    private List<Integer> moveAttempts() {
        return moveFrames().stream().map(f -> (int) f[2]).toList();
    }

    private List<byte[]> moveFrames() {
        return roccaRadio.framesFromApp().stream()
                .filter(f -> f[0] == 2 && new String(f, 13, f.length - 13, StandardCharsets.UTF_8).startsWith("~M"))
                .toList();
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
}
