package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.client.MoveState;
import meshcorechess.fake.AirPacket;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.GameMessage.Colour;

/** Sending a move with retries, real clients on fake radios that are neighbours (protocol §7.1, §7.2, MES-9). */
class RetriesTest {

    private static final int E2 = 12, E4 = 28;
    private static final int CMD_SEND_TXT_MSG = 2, CMD_RESET_PATH = 13;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio roccaRadio;
    private Client rocca;
    private int frameMark;
    private int airMark;
    private long t0;

    @BeforeEach
    void aGameWhereRoccaIsToMove() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        FakeRadio colleRadio = new FakeRadio("Colle", scheduler, mesh);
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
        rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        rocca.invite("Colle", Colour.WHITE);
        scheduler.advance(10_000);
        colle.accept("Rocca");
        scheduler.advance(10_000);
    }

    @Test
    void noAnswerMeansThreeDirectTriesAResetAndAFloodThenNothing() {
        mesh.remove("Colle");
        play();
        scheduler.advance(3_600_000);
        assertEquals(List.of("send 0", "send 1", "send 2", "reset", "send 3"), commands());
        assertEquals(List.of("Rocca DM direct", "Rocca DM direct", "Rocca DM direct", "Rocca DM flood"), air());
        assertEquals(MoveState.NOT_DELIVERED, rocca.myMoveState("Colle"));
    }

    @Test
    void everyTryHasANewTimestamp() {
        mesh.remove("Colle");
        play();
        scheduler.advance(60_000);
        List<Long> ts = sends().stream().map(f -> u32(f, 3)).toList();
        assertEquals(4, ts.size());
        for (int i = 1; i < ts.size(); i++) {
            assertTrue(ts.get(i) > ts.get(i - 1), "strictly increasing: " + ts);
        }
    }

    @Test
    void theRetriesFollowTheRadiosTimeoutPlusTwoSeconds() {
        mesh.remove("Colle");
        play();
        // est_timeout of the fake radio: direct to a neighbour 1350 ms, flood 2100 ms (MyMesh.cpp:872-883)
        scheduler.advance(14_149);
        assertEquals(List.of(0L, 3_350L, 6_700L, 10_050L),
                mesh.airLog().subList(airMark, mesh.airLog().size()).stream().map(a -> a.timeMillis() - t0).toList());
        assertEquals(MoveState.SENDING, rocca.myMoveState("Colle"), "still waiting for the flood's ACK");
        scheduler.advance(2);
        assertEquals(MoveState.NOT_DELIVERED, rocca.myMoveState("Colle"));
    }

    @Test
    void aLateAckForTheFirstTryStopsTheRetries() {
        mesh.delayNext("Colle", "ACK", 4_000); // arrives after attempt 1 was sent (3.35 s)
        play();
        scheduler.advance(500);
        mesh.remove("Colle"); // attempt 1 is not heard: only attempt 0's ACK can confirm
        scheduler.advance(60_000);
        assertEquals(List.of("send 0", "send 1"), commands(), "no attempt 2");
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
    }

    @Test
    void aRefusedSendIsRepeatedAfterFiveSeconds() {
        roccaRadio.failNextSends(3); // ERR_CODE_TABLE_FULL
        play();
        scheduler.advance(60_000);
        assertEquals(List.of("send 0", "send 0", "send 0", "send 0"), commands(), "the same attempt");
        List<AirPacket> on = mesh.airLog().subList(airMark, mesh.airLog().size());
        assertEquals("Rocca DM", on.get(0).from() + " " + on.get(0).kind());
        assertEquals(15_000, on.get(0).timeMillis() - t0, "3 × 5 s");
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
    }

    @Test
    void aFourthRefusalMeansNotDelivered() {
        roccaRadio.failNextSends(4);
        play();
        scheduler.advance(3_600_000);
        assertEquals(List.of("send 0", "send 0", "send 0", "send 0"), commands());
        assertEquals(List.of(), air(), "nothing went on air");
        assertEquals(MoveState.NOT_DELIVERED, rocca.myMoveState("Colle"));
        assertTrue(rocca.canRetry("Colle"));
    }

    private void play() {
        frameMark = roccaRadio.framesFromApp().size();
        airMark = mesh.airLog().size();
        t0 = scheduler.nowMillis();
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
    }

    /** SEND_TXT_MSG (with its attempt) and RESET_PATH frames Rocca's client sent since the move. */
    private List<String> commands() {
        return roccaRadio.framesFromApp().subList(frameMark, roccaRadio.framesFromApp().size()).stream()
                .filter(f -> f[0] == CMD_SEND_TXT_MSG || f[0] == CMD_RESET_PATH)
                .map(f -> f[0] == CMD_RESET_PATH ? "reset" : "send " + f[2]).toList();
    }

    private List<byte[]> sends() {
        return roccaRadio.framesFromApp().subList(frameMark, roccaRadio.framesFromApp().size()).stream()
                .filter(f -> f[0] == CMD_SEND_TXT_MSG).toList();
    }

    private List<String> air() {
        return mesh.airLog().subList(airMark, mesh.airLog().size()).stream()
                .map(a -> a.from() + " " + a.kind() + " " + a.route()).toList();
    }

    private Client client(FakeRadio radio, long seed) {
        Client c = new Client(radio.link(), scheduler, new Random(seed));
        c.connect();
        scheduler.runUntilIdle();
        return c;
    }

    private static long u32(byte[] b, int at) {
        return (b[at] & 0xffL) | (b[at + 1] & 0xffL) << 8 | (b[at + 2] & 0xffL) << 16 | (b[at + 3] & 0xffL) << 24;
    }
}
