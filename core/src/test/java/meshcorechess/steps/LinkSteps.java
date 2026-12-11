package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

/** Steps for the radio link (specs/scenarios/connection-lost.feature, MES-14). */
public class LinkSteps {

    private final World world;
    private String lastMoveBefore;

    public LinkSteps(World world) {
        this.world = world;
    }

    /** After 1.e4 e5: Rocca (White) is to move. */
    @Given("{word} and {word} are playing")
    public void playing(String white, String black) {
        PlaySteps play = new PlaySteps(world);
        play.playingGame(white, black, "Kq", white);
        assertTrue(play.play(white, "e2-e4"));
        world.letMessagesTravel();
        assertTrue(play.play(black, "e7-e5"));
        world.letMessagesTravel();
    }

    /**
     * Rocca has just played e2-e4: "Sending" = the radio has the command but has not answered yet; "Not delivered" =
     * the opponent's radio was off while all attempts ran out, and is on again (MES-16, owner's OK).
     */
    @Given("{word}'s move is {string}")
    public void moveIs(String who, String state) {
        PlaySteps play = new PlaySteps(world);
        play.playingGame("Rocca", "Colle", "Kq", who);
        String other = opponent(who);
        if (state.equals("Not delivered")) {
            world.mesh.remove(other);
        }
        assertTrue(play.play(who, "e2-e4"));
        if (state.equals("Not delivered")) {
            world.scheduler.advance(120_000);
            world.mesh.restore(other);
        }
        assertEquals(state, world.player(who).client().myMoveState(other).label());
    }

    /** The link drops; the client finds it again by itself (the first attempt is 1 s later, §7.5). */
    @When("{word}'s radio link drops and comes back")
    public void dropsAndComesBack(String who) {
        lastMoveBefore = world.player(who).client().lastMove(opponent(who));
        world.airMark = world.mesh.airLog().size();
        world.player(who).radio().dropLink();
        world.letMessagesTravel();
    }

    /** Same board, connected again with nothing sent on air, and the next move goes through. */
    @Then("{word}'s game is unchanged")
    public void gameUnchanged(String who) {
        var c = world.player(who).client();
        String other = opponent(who);
        assertEquals(lastMoveBefore, c.lastMove(other), "the same board");
        assertEquals("Connected", c.status());
        assertEquals(List.of(), world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()),
                "reconnecting sends nothing on air");
        assertTrue(new PlaySteps(world).play(who, "g1-f3"), who + " can move");
        world.letMessagesTravel();
        assertEquals("g1-f3", world.player(other).client().lastMove(who), "and the move arrives");
    }

    /** After Rocca's e2-e4 was delivered, Rocca's link drops and stays down. */
    @Given("{word}'s radio link is down")
    public void linkIsDown(String who) {
        new PlaySteps(world).moveIs(who, "e2-e4", "Delivered");
        world.player(who).radio().linkDown();
        world.letMessagesTravel();
        assertEquals("Reconnecting", world.player(who).client().status());
    }

    @When("{word}'s link comes back")
    public void linkComesBack(String who) {
        world.player(who).radio().linkBack();
        world.scheduler.advance(60_000); // the next attempt is at most 60 s away (§7.5)
        assertEquals("Connected", world.player(who).client().status());
    }

    /**
     * After Rocca's e2-e4 was delivered, Rocca's link drops; Colle's e7-e5 waits in Rocca's radio queue, which the
     * restart empties. The radio boots, the client reconnects.
     */
    @When("{word}'s radio restarts during the game")
    public void radioRestarts(String who) {
        String other = opponent(who);
        new PlaySteps(world).moveIs(who, "e2-e4", "Delivered");
        world.player(who).radio().linkDown();
        world.letMessagesTravel();
        assertTrue(new PlaySteps(world).play(other, "e7-e5"));
        world.letMessagesTravel();
        assertEquals("Delivered", world.player(other).client().myMoveState(who).label(), "ACKed by the radio");
        world.player(who).radio().restart();
        world.scheduler.advance(90_000);
        assertEquals("Connected", world.player(who).client().status());
        assertEquals("e2-e4", world.player(who).client().lastMove(other), "Colle's move was lost in the restart");
        restarted = who;
    }

    private String restarted;

    @Then("the game continues; anything lost is recovered by a nudge")
    public void recoveredByNudge() {
        String who = restarted;
        String other = opponent(who);
        var c = world.player(who).client();
        world.scheduler.advance(3_600_000);
        assertTrue(c.canNudge(other), "after an hour of silence");
        c.nudge(other);
        world.letMessagesTravel();
        assertEquals("e7-e5", c.lastMove(other), "the nudge brought the move back");
        assertTrue(new PlaySteps(world).play(who, "g1-f3"), "and the game goes on");
        world.letMessagesTravel();
        assertEquals("g1-f3", world.player(other).client().lastMove(who));
    }

    /** The move's text went on air twice from Rocca's radio: before the drop and after it. */
    @Then("the move is sent once more")
    public void sentOnceMore() {
        long dms = world.mesh.airLog().stream().filter(p -> p.from().equals("Rocca") && p.kind().equals("DM"))
                .count();
        assertEquals(3, dms, "the invite, the move, and the move again");
    }

    static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
