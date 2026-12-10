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

    @When("the players reach {}")
    public void thePlayersReach(String ending) throws java.io.IOException {
        String file = switch (ending) {
            case "checkmate" -> "checkmate";
            case "stalemate" -> "stalemate";
            case "insufficient material" -> "insufficient-material";
            case "the 50-move rule" -> "fifty-move-rule";
            case "threefold repetition" -> "threefold-repetition";
            default -> throw new IllegalArgumentException("no scripted game for " + ending);
        };
        playingGame("Rocca", "Colle", "Kq", "Rocca");
        playScripted(file);
    }

    @Then("both see {string}")
    public void bothSee(String result) {
        for (Player p : world.players.values()) {
            assertEquals(result, p.client().result(opponent(p.name())), p.name() + "'s result");
        }
    }

    @Then("no message is sent after the last move")
    public void noMessageAfterTheLastMove() {
        List<AirPacket> log = world.mesh.airLog();
        List<String> sinceLastMove = log.subList(world.airMark, log.size()).stream()
                .map(p -> p.from() + " " + p.kind()).toList();
        assertEquals(2, sinceLastMove.size(), "the last move and its ACK only: " + sinceLastMove);
        world.scheduler.advance(3_600_000);
        assertEquals(log.size(), world.mesh.airLog().size(), "nothing in the hour after");
    }

    /** Plays a game from src/test/resources/games, White (Rocca) first; marks the air log before the last ply. */
    void playScripted(String name) throws java.io.IOException {
        List<String> moves = ScriptedGames.read(name);
        String[] side = {"Rocca", "Colle"};
        for (int i = 0; i < moves.size(); i++) {
            world.airMark = world.mesh.airLog().size();
            String who = side[i % 2];
            assertTrue(play(who, moves.get(i)), who + " may play " + moves.get(i) + " (ply " + (i + 1) + ")");
            world.letMessagesTravel();
        }
    }

    private int gameStartMark;
    /** Draw offers made (and declined) during the long game: two messages each. */
    private int drawOffers;

    /** Every 60 plies, from ply 31, the player to move offers a draw, the other declines, then the move (MES-11). */
    @When("they play a {int}-ply game with promotions, castling, en passant and draw offers")
    public void theyPlayALongGame(int plies) {
        List<String> moves;
        try {
            moves = ScriptedGames.read("long-300");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        assertEquals(plies, moves.size());
        assertTrue(Specials.count(moves).allPresent(), "the scripted game has them all: " + Specials.count(moves));
        gameStartMark = world.mesh.airLog().size();
        String[] side = {"Rocca", "Colle"};
        for (int i = 0; i < moves.size(); i++) {
            String who = side[i % 2];
            String other = side[(i + 1) % 2];
            if (i % 60 == 30) {
                world.player(who).client().offerDraw(other);
                world.letMessagesTravel();
                assertTrue(world.player(other).client().drawOffered(who), "offer at ply " + i);
                world.player(other).client().declineDraw(who);
                world.letMessagesTravel();
                drawOffers++;
            }
            assertTrue(play(who, moves.get(i)), who + " may play " + moves.get(i) + " (ply " + (i + 1) + ")");
            world.letMessagesTravel();
        }
        assertEquals(5, drawOffers);
        for (Player p : world.players.values()) {
            assertEquals(null, p.client().result(opponent(p.name())), "the game is still on");
        }
    }

    @Then("every game message on air is {int} bytes")
    public void everyGameMessageIs(int bytes) {
        List<AirPacket> log = world.mesh.airLog();
        List<Integer> sizes = log.stream().filter(p -> p.kind().equals("DM")).map(AirPacket::bytes).distinct().toList();
        assertEquals(List.of(bytes), sizes, "sizes of all " + log.stream().filter(p -> p.kind().equals("DM")).count()
                + " direct messages");
    }

    @Then("the first and the last move are the same size")
    public void firstAndLastMoveSameSize() {
        List<AirPacket> moves = world.mesh.airLog().subList(gameStartMark, world.mesh.airLog().size()).stream()
                .filter(p -> p.kind().equals("DM")).toList();
        assertEquals(300 + 2 * drawOffers, moves.size(), "one message per ply, two per declined draw offer");
        assertEquals(moves.get(0).bytes(), moves.get(moves.size() - 1).bytes());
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
