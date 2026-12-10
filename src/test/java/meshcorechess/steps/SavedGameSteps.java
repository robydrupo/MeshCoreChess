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

    static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
