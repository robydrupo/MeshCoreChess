package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.RawApp;

/** Steps for nudges (specs/scenarios/nudge.feature, MES-12). */
public class NudgeSteps {

    private static final long HOUR = 3_600_000;

    private final World world;

    public NudgeSteps(World world) {
        this.world = world;
    }

    @Given("{word}'s move is {string} and {word} has been silent for {int} hour")
    public void deliveredAndSilent(String who, String state, String other, int hours) {
        new PlaySteps(world).moveIs(who, "e2-e4", state);
        world.scheduler.advance(hours * HOUR);
    }

    /**
     * Colle's app is disconnected while Giulia's 16 messages fill Colle's radio queue; Rocca's move is then ACKed and
     * dropped (MyMesh.cpp:225-245). Colle's app reconnects and reads the queue; an hour passes.
     */
    @Given("{word}'s move was acknowledged by {word}'s radio but dropped before {word}'s client read it")
    public void acknowledgedButLost(String who, String other, String alsoOther) {
        new PlaySteps(world).playingGame(who, other, "Kq", who);
        Player receiver = world.player(other);
        FakeRadio giulia = new FakeRadio("Giulia", world.scheduler, world.mesh);
        giulia.addNeighbour(other);
        receiver.radio().addNeighbour("Giulia");
        RawApp giuliaApp = new RawApp(giulia);
        world.scheduler.runUntilIdle();
        receiver.radio().disconnectApp();
        for (int i = 0; i < 16; i++) {
            giuliaApp.sendText(other, 0, 1_767_230_000L + i, "hi " + i);
        }
        world.letMessagesTravel();
        assertTrue(new PlaySteps(world).play(who, "e2-e4"));
        world.letMessagesTravel();
        assertEquals("Delivered", world.player(who).client().myMoveState(other).label(), "ACKed by the radio");
        receiver.client().connect();
        world.letMessagesTravel();
        assertEquals(null, receiver.client().lastMove(who), "the move was dropped");
        assertEquals(16, receiver.client().chat("Giulia").size(), "Giulia's messages were read");
        world.scheduler.advance(HOUR);
    }

    /** Rocca has played e2-e4 and it was delivered; Colle's e7-e5 is ACKed by Rocca's radio and dropped. */
    @Given("{word} moved but the move never reached {word}")
    public void movedButNeverReached(String who, String other) {
        new PlaySteps(world).moveIs(other, "e2-e4", "Delivered");
        lostOnTheWay(who, "e7-e5", other);
        assertEquals("e2-e4", world.player(other).client().lastMove(who), "the reply was dropped");
        world.scheduler.advance(HOUR);
    }

    @Then("{word}'s board shows {word}'s move")
    public void boardShowsTheirMove(String who, String other) {
        assertEquals("e7-e5", world.player(who).client().lastMove(other));
    }

    /**
     * The receiver's app is disconnected while Giulia's 16 messages fill the receiver's radio queue; the sender's
     * move is then ACKed and dropped (MyMesh.cpp:225-245). The receiver's app reconnects and reads the queue.
     */
    private void lostOnTheWay(String sender, String move, String receiverName) {
        Player receiver = world.player(receiverName);
        FakeRadio giulia = new FakeRadio("Giulia", world.scheduler, world.mesh);
        giulia.addNeighbour(receiverName);
        receiver.radio().addNeighbour("Giulia");
        RawApp giuliaApp = new RawApp(giulia);
        world.scheduler.runUntilIdle();
        receiver.radio().disconnectApp();
        for (int i = 0; i < 16; i++) {
            giuliaApp.sendText(receiverName, 0, 1_767_230_000L + i, "hi " + i);
        }
        world.letMessagesTravel();
        assertTrue(new PlaySteps(world).play(sender, move));
        world.letMessagesTravel();
        assertEquals("Delivered", world.player(sender).client().myMoveState(receiverName).label(),
                "ACKed by the radio");
        receiver.client().connect();
        world.letMessagesTravel();
        assertEquals(16, receiver.client().chat("Giulia").size(), "Giulia's messages were read");
    }

    @Then("{word}'s board shows the move")
    public void boardShowsTheMove(String who) {
        assertEquals("e2-e4", world.player(who).client().lastMove(opponent(who)));
    }

    /** After Rocca's move was delivered; an hour of silence follows. */
    @Given("{word}'s radio is off")
    public void radioOff(String who) {
        String other = opponent(who);
        new PlaySteps(world).moveIs(other, "e2-e4", "Delivered");
        world.mesh.remove(who);
        world.scheduler.advance(HOUR);
    }

    private static final long MINUTE = 60_000;

    /** Rocca's e2-e4 is delivered; Colle's app is closed, so nobody answers while the clock runs. */
    @Then("the Nudge button appears only after {int} hour of silence")
    public void nudgeAppearsAfter(int hours) {
        new PlaySteps(world).moveIs("Rocca", "e2-e4", "Delivered");
        world.player("Colle").radio().disconnectApp();
        var rocca = world.player("Rocca").client();
        assertFalse(rocca.canNudge("Colle"), "not right after Delivered");
        world.scheduler.advance(hours * HOUR - MINUTE);
        assertFalse(rocca.canNudge("Colle"), "not a minute before");
        world.scheduler.advance(MINUTE);
        assertTrue(rocca.canNudge("Colle"), "after " + hours + " hour of silence");
    }

    @Then("{word} can nudge at most once every {int} minutes")
    public void nudgeAtMostEvery(String who, int minutes) {
        var c = world.player(who).client();
        String other = opponent(who);
        c.nudge(other);
        world.scheduler.advance(MINUTE);
        assertEquals("Delivered", c.myMoveState(other).label(), "the nudge reached the radio; nobody answers");
        assertFalse(c.canNudge(other), "not right after a nudge");
        world.scheduler.advance((minutes - 2) * MINUTE);
        assertFalse(c.canNudge(other), "not a minute before");
        world.scheduler.advance(MINUTE);
        assertTrue(c.canNudge(other), minutes + " minutes after the last nudge");
    }

    @When("{word} nudges")
    public void nudges(String who) {
        String other = opponent(who);
        assertTrue(world.player(who).client().canNudge(other), who + " can nudge");
        world.airMark = world.mesh.airLog().size();
        world.player(who).client().nudge(other);
        world.scheduler.advance(60_000); // long enough for every try of the nudge and the answer
    }

    static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
