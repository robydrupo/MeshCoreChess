package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.fake.AirPacket;
import meshcorechess.game.Digits;
import meshcorechess.game.GameMessage.Colour;

/** Steps about playing moves. Thin adapter: scenario words → client API and fake radios. */
public final class PlaySteps {

    private final World world;

    public PlaySteps(World world) {
        this.world = world;
    }

    @Given("{word} and {word} are playing game {string}, {word} is White")
    public void playingGame(String a, String b, String game, String white) {
        world.gameIds.put(white, new int[] {Digits.valueOf(game, 0)});
        world.players(a, b);
        String black = white.equals(a) ? b : a;
        world.player(white).client().invite(black, Colour.WHITE);
        world.letMessagesTravel();
        world.player(black).client().accept(white);
        world.letMessagesTravel();
    }

    @When("{word} plays {word}")
    public void plays(String who, String move) {
        world.airMark = world.mesh.airLog().size();
        assertTrue(play(who, move), who + " may play " + move);
        world.letMessagesTravel();
    }

    @Given("{word}'s move {word} is {string}")
    public void moveIs(String who, String move, String state) {
        playingGame("Rocca", "Colle", "Kq", who);
        plays(who, move);
        seesTheMoveAs(who, state);
    }

    @Then("{word} sees {word} as {string}")
    public void seesMoveAs(String who, String move, String state) {
        Player p = world.player(who);
        assertEquals(state, p.client().myMoveState(opponent(who)).label(), "state of " + who + "'s " + move);
    }

    /** "Given it is X's turn" (see StartSteps.itIsTurn): sets up a game where X is to move. */
    void setUpTurn(String who) {
        moveIs(who.equals("Colle") ? "Rocca" : "Colle", "e2-e4", "Delivered"); // the other player, White, moved
    }

    @Then("{word} cannot move")
    public void cannotMove(String who) {
        int before = world.mesh.airLog().size();
        assertEquals(false, play(who, "d2-d4"), "a legal-looking move out of turn");
        world.letMessagesTravel();
        assertEquals(before, world.mesh.airLog().size(), "nothing on air");
    }

    @Then("{word} cannot play an illegal move")
    public void cannotPlayIllegal(String who) {
        int before = world.mesh.airLog().size();
        assertEquals(false, play(who, "e7-e4"), "a pawn cannot jump three squares");
        assertEquals(false, play(who, "e8-e7"), "the king cannot move onto its own pawn");
        world.letMessagesTravel();
        assertEquals(before, world.mesh.airLog().size(), "nothing on air");
        assertTrue(world.player(who).client().games().get(0).yourTurn(), "still " + who + "'s turn");
    }

    @Then("{word}'s board shows {word} and it is {word}'s turn")
    public void boardShows(String who, String move, String turn) {
        Player p = world.player(who);
        assertEquals(move, p.client().lastMove(opponent(who)));
        assertEquals(who.equals(turn), p.client().games().get(0).yourTurn(), who + "'s turn");
    }

    @Then("{word} sees the move as {string}")
    public void seesTheMoveAs(String who, String state) {
        assertEquals(state, world.player(who).client().myMoveState(opponent(who)).label());
    }

    @Then("the air log shows exactly:")
    public void theAirLogShowsExactly(DataTable table) {
        List<String> expected = table.asMaps().stream()
                .map((Map<String, String> r) -> r.get("from") + " " + r.get("kind") + " " + r.get("route") + " "
                        + r.get("bytes"))
                .toList();
        List<AirPacket> log = world.mesh.airLog();
        List<String> actual = log.subList(world.airMark, log.size()).stream()
                .map(p -> p.from() + " " + p.kind() + " " + p.route() + " " + p.bytes()).toList();
        assertEquals(expected, actual);
    }

    boolean play(String who, String move) {
        String m = move.replace("-", "").replace("=", "");
        int from = square(m.substring(0, 2));
        int to = square(m.substring(2, 4));
        char pro = m.length() > 4 ? m.charAt(4) : 0;
        return world.player(who).client().play(opponent(who), from, to, pro);
    }

    String opponent(String name) {
        return world.players.keySet().stream().filter(n -> !n.equals(name)).findFirst().orElseThrow();
    }

    static int square(String s) {
        return (s.charAt(0) - 'a') + 8 * (s.charAt(1) - '1');
    }
}
