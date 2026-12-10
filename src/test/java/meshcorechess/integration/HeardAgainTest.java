package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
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

/** A move "Not delivered" and the opponent heard again (protocol §7.2, MES-16). The radios are neighbours. */
class HeardAgainTest {

    private static final int E2 = 12, E4 = 28;
    private static final long MINUTE = 60_000;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio roccaRadio;
    private Client rocca;
    private Client colle;

    /** Rocca's e2-e4 got no ACK while Colle's radio was off; Colle's radio is on again. */
    @BeforeEach
    void notDelivered() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        FakeRadio colleRadio = new FakeRadio("Colle", scheduler, mesh);
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
        roccaRadio.addContact("Giulia");
        rocca = client(roccaRadio, 1);
        colle = client(colleRadio, 2);
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();
        mesh.remove("Colle");
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        scheduler.advance(2 * MINUTE);
        mesh.restore("Colle");
        assertEquals(MoveState.NOT_DELIVERED, rocca.myMoveState("Colle"));
    }

    @Test
    void anAdvertGivesOneNewSequenceAndNoMoreForTenMinutes() {
        mesh.remove("Colle"); // the adverts come a way Rocca's messages cannot follow
        int mark = moveAttempts().size();
        long first = scheduler.nowMillis();
        for (int minute = 0; minute < 10; minute++) {
            roccaRadio.hearAdvertFrom("Colle");
            scheduler.advance(MINUTE - 1);
        }
        assertEquals(List.of(0, 1, 2, 3), moveAttempts().subList(mark, moveAttempts().size()), "one sequence");
        assertEquals(MoveState.NOT_DELIVERED, rocca.myMoveState("Colle"));
        scheduler.advance(first + 10 * MINUTE - scheduler.nowMillis());
        roccaRadio.hearAdvertFrom("Colle");
        scheduler.advance(1);
        assertEquals(List.of(0, 1, 2, 3, 0), moveAttempts().subList(mark, moveAttempts().size()),
                "ten minutes after the first resend, an advert resends again");
    }

    @Test
    void aChatMessageFromTheOpponentCountsAsHeard() {
        assertTrue(colle.sendChat("Rocca", "hi"));
        travel();
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
        assertEquals("e2-e4", colle.lastMove("Rocca"));
    }

    @Test
    void anAdvertFromSomeoneElseChangesNothing() {
        int mark = moveAttempts().size();
        roccaRadio.hearAdvertFrom("Giulia");
        travel();
        assertEquals(mark, moveAttempts().size());
        assertEquals(MoveState.NOT_DELIVERED, rocca.myMoveState("Colle"));
    }

    @Test
    void anAdvertWhileMyMoveIsDeliveredSendsNothing() {
        rocca.retry("Colle");
        travel();
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
        int air = mesh.airLog().size();
        roccaRadio.hearAdvertFrom("Colle");
        travel();
        assertEquals(air, mesh.airLog().size());
    }

    /** The attempt byte of each CMD_SEND_TXT_MSG carrying a move (MyMesh.cpp:1121-1129). */
    private List<Integer> moveAttempts() {
        return roccaRadio.framesFromApp().stream()
                .filter(f -> f[0] == 2 && new String(f, 13, f.length - 13, StandardCharsets.UTF_8).startsWith("~M"))
                .map(f -> (int) f[2]).toList();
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
