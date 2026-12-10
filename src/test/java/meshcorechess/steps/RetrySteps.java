package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.fake.AirPacket;

/** Steps for retries (specs/scenarios/retries.feature, MES-9). */
public class RetrySteps {

    /** Long enough for every attempt of one message to run out. */
    private static final long ALL_ATTEMPTS_MILLIS = 60_000;

    private final World world;

    public RetrySteps(World world) {
        this.world = world;
    }

    @Given("{word} and {word} are playing and {word}'s radio is out of range")
    public void playingAndOutOfRange(String a, String b, String gone) {
        new PlaySteps(world).playingGame(a, b, "Kq", a);
        world.mesh.remove(gone);
    }

    @When("{word} plays a move")
    public void playsAMove(String who) {
        world.airMark = world.mesh.airLog().size();
        Player p = world.player(who);
        String move = p.client().games().get(0).yourColour() == meshcorechess.game.GameMessage.Colour.WHITE
                && p.client().lastMove(opponent(who)) == null ? "e2-e4" : "g1-f3";
        assertTrue(new PlaySteps(world).play(who, move), who + " may play " + move);
        world.letMessagesTravel();
    }

    @Given("the next message from {word} will be lost")
    public void nextMessageLost(String who) {
        new PlaySteps(world).playingGame("Rocca", "Colle", "Kq", "Rocca");
        world.mesh.dropNext(who, "DM");
    }

    @Then("{word} sees the move once")
    public void seesTheMoveOnce(String who) {
        Player p = world.player(who);
        String other = opponent(who);
        assertEquals("e2-e4", p.client().lastMove(other));
        assertTrue(p.client().games().get(0).yourTurn(), "applied once: it is " + who + "'s turn");
        assertEquals(List.of(), p.client().notices(), "no alarm");
        assertEquals(1, world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()).stream()
                .filter(a -> a.from().equals(who) && a.kind().equals("ACK")).count(), "one ACK: one copy arrived");
    }

    @Then("after {int} tries {word} sees {string} and a Retry button")
    public void afterTries(int tries, String who, String state) {
        world.scheduler.advance(ALL_ATTEMPTS_MILLIS);
        assertEquals(tries, sent(who, "DM").size(), who + "'s tries: " + sent(who, "DM"));
        assertEquals(state, world.player(who).client().myMoveState(opponent(who)).label());
        assertTrue(world.player(who).client().canRetry(opponent(who)), "Retry offered");
    }

    @Then("nothing more is sent until {word} presses Retry")
    public void nothingUntilRetry(String who) {
        int before = world.mesh.airLog().size();
        world.scheduler.advance(3_600_000);
        assertEquals(before, world.mesh.airLog().size(), "silence for an hour");
        world.player(who).client().retry(opponent(who));
        world.scheduler.advance(1_000);
        List<AirPacket> after = world.mesh.airLog().subList(before, world.mesh.airLog().size());
        assertEquals(List.of(who + " DM"), after.stream().map(a -> a.from() + " " + a.kind()).toList(),
                "Retry sends the move again");
        assertEquals("Sending", world.player(who).client().myMoveState(opponent(who)).label());
    }

    private List<AirPacket> sent(String who, String kind) {
        return world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()).stream()
                .filter(a -> a.from().equals(who) && a.kind().equals(kind)).toList();
    }

    private static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
