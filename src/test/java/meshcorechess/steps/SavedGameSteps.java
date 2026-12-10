package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.game.Board;

/** Steps for saved games (specs/scenarios/saved-games.feature, MES-15). */
public class SavedGameSteps {

    private final World world;
    private Board boardBefore;
    private boolean turnBefore;
    private String stateBefore;

    public SavedGameSteps(World world) {
        this.world = world;
    }

    @When("{word} closes the client and opens it again")
    public void closesAndOpens(String who) {
        var c = world.player(who).client();
        String other = opponent(who);
        boardBefore = c.position(other);
        turnBefore = c.games().get(0).yourTurn();
        stateBefore = c.myMoveState(other).label();
        world.stopClient(who);
        world.startClientAgain(who);
    }

    /** And the game goes on: the next move reaches the opponent (the chain hash was kept). */
    @Then("{word} sees the same board, the same turn and the same state of the last move")
    public void sameBoardTurnState(String who) {
        var c = world.player(who).client();
        String other = opponent(who);
        assertEquals("Connected", c.status());
        assertEquals(boardBefore, c.position(other), "the same board");
        assertEquals(turnBefore, c.games().get(0).yourTurn(), "the same turn");
        assertEquals(stateBefore, c.myMoveState(other).label(), "the same state of the last move");
        assertTrue(new PlaySteps(world).play(who, "g1-f3"), "the game goes on");
        world.letMessagesTravel();
        assertEquals("g1-f3", world.player(other).client().lastMove(who));
    }

    @When("{word} plays a move and the client crashes before the radio gets it")
    public void playsAndCrashes(String who) {
        new PlaySteps(world).playingGame("Rocca", "Colle", "Kq", who);
        world.airMark = world.mesh.airLog().size();
        assertTrue(new PlaySteps(world).play(who, "e2-e4"));
        world.stopClient(who); // saved, but the frame never reaches the radio
        world.letMessagesTravel();
        assertEquals(java.util.List.of(), world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()),
                "nothing went on air");
    }

    @When("{word} opens the client again")
    public void opensAgain(String who) {
        world.startClientAgain(who);
    }

    @Then("the move is sent")
    public void theMoveIsSent() {
        assertEquals("Delivered", world.player("Rocca").client().myMoveState("Colle").label());
        assertEquals(1, world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()).stream()
                .filter(a -> a.from().equals("Rocca") && a.kind().equals("DM")).count(), "on air once");
    }

    @Then("{word} sees it once")
    public void seesItOnce(String who) {
        var c = world.player(who).client();
        assertEquals("e2-e4", c.lastMove(opponent(who)));
        assertTrue(c.games().get(0).yourTurn(), "applied once");
        assertEquals(java.util.List.of(), c.notices(), "no alarm");
    }

    private static final java.util.List<String> FOOLS_MATE = java.util.List.of("f2-f3", "e7-e5", "g2-g4", "d8-h4");

    /** Rocca (White) is mated in two moves. */
    @io.cucumber.java.en.Given("a finished game")
    public void aFinishedGame() {
        PlaySteps play = new PlaySteps(world);
        play.playingGame("Rocca", "Colle", "Kq", "Rocca");
        for (int i = 0; i < FOOLS_MATE.size(); i++) {
            assertTrue(play.play(i % 2 == 0 ? "Rocca" : "Colle", FOOLS_MATE.get(i)));
            world.letMessagesTravel();
        }
        assertEquals("Checkmate, Black wins", world.player("Rocca").client().result("Colle"));
    }

    /** Also after the client was closed and opened again: finished games are kept. */
    @Then("{word} can review its moves, read-only")
    public void canReview(String who) {
        String other = opponent(who);
        world.stopClient(who);
        world.startClientAgain(who);
        var c = world.player(who).client();
        assertEquals(FOOLS_MATE, c.review(other));
        assertEquals("Checkmate, Black wins", c.result(other));
        int air = world.mesh.airLog().size();
        assertEquals(false, new PlaySteps(world).play(who, "a2-a3"), "read-only");
        world.letMessagesTravel();
        assertEquals(air, world.mesh.airLog().size(), "nothing on air");
    }

    static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
