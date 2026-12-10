package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.client.Client;

/** Steps for endings a player chooses (specs/scenarios/resign-draw.feature, MES-11). */
public class EndingSteps {

    private final World world;

    public EndingSteps(World world) {
        this.world = world;
    }

    @When("{word} resigns")
    public void resigns(String who) {
        startGameIfNone();
        world.player(who).client().resign(opponent(who));
        world.letMessagesTravel();
    }

    @When("{word} offers a draw")
    public void offersDraw(String who) {
        startGameIfNone();
        world.player(who).client().offerDraw(opponent(who));
        world.letMessagesTravel();
    }

    /** Both answers in turn: a decline, then (after a new offer on the answerer's turn) a move. */
    @When("{word} declines, or plays a move instead")
    public void declinesOrMoves(String who) {
        String offerer = opponent(who);
        Client answerer = world.player(who).client();
        assertTrue(answerer.drawOffered(offerer), who + " sees the offer");
        answerer.declineDraw(offerer);
        world.letMessagesTravel();
        assertTrue(world.player(offerer).client().notices().contains(who + " declined the draw"),
                offerer + " sees " + world.player(offerer).client().notices());
        assertOfferGone(who);

        PlaySteps play = new PlaySteps(world);
        assertTrue(play.play(offerer, "g1-f3"));
        world.letMessagesTravel();
        world.player(offerer).client().offerDraw(who);
        world.letMessagesTravel();
        assertTrue(answerer.drawOffered(offerer), who + " sees the second offer");
        assertTrue(play.play(who, "b8-c6"), "a move instead of an answer");
        world.letMessagesTravel();
    }

    @Then("the game goes on and the offer is gone")
    public void gameGoesOn() {
        assertOfferGone("Colle");
        for (Player p : world.players.values()) {
            assertNull(p.client().result(opponent(p.name())), p.name() + "'s game goes on");
        }
        assertTrue(new PlaySteps(world).play("Rocca", "f1-c4"), "Rocca can still move");
    }

    private void assertOfferGone(String answerer) {
        String offerer = opponent(answerer);
        assertFalse(world.player(answerer).client().drawOffered(offerer), answerer + " has no offer to answer");
        assertFalse(world.player(offerer).client().drawOfferOpen(answerer), offerer + "'s offer is closed");
    }

    /** Both act at the same moment, so the two messages are on air at the same time. */
    @When("{word} resigns while {word}'s move is on its way")
    public void resignsWhileMoveOnItsWay(String who, String mover) {
        assertTrue(new PlaySteps(world).play(mover, "e7-e5"), mover + " moves");
        world.player(who).client().resign(opponent(who));
        world.letMessagesTravel();
    }

    @When("{word} accepts {word}'s draw offer while {word}'s next move is on its way")
    public void acceptsWhileMoveOnItsWay(String who, String offerer, String alsoOfferer) {
        offersDraw(offerer);
        assertTrue(world.player(who).client().drawOffered(offerer), who + " sees the offer");
        assertTrue(new PlaySteps(world).play(offerer, "g1-f3"), offerer + " moves");
        world.player(who).client().acceptDraw(offerer);
        world.letMessagesTravel();
        for (Player p : world.players.values()) {
            assertEquals("g1-f3", p.client().notCounted(opponent(p.name())), p.name() + ": the move is not counted");
        }
    }

    /**
     * Abandon is R on air (protocol §8.3). As agreed with the owner, the opponent's "later move" is one that crosses
     * the R: Colle is to move and moves at the same moment Rocca abandons.
     */
    @When("{word} abandons the game")
    public void abandons(String who) {
        String other = opponent(who);
        new PlaySteps(world).setUpTurn(other);
        world.airMark = world.mesh.airLog().size();
        assertTrue(new PlaySteps(world).play(other, "e7-e5"), other + " moves");
        world.player(who).client().abandon(other);
        world.letMessagesTravel();
    }

    @Then("{word} is told {word} left")
    public void toldLeft(String who, String leaver) {
        assertEquals(who + " wins by resignation", world.player(who).client().result(leaver));
    }

    @Then("a later move from {word} gets {string}")
    public void laterMoveGets(String who, String what) {
        assertEquals("game not found", what, "the only reply this step knows");
        String leaver = opponent(who);
        assertEquals(List.of(), world.player(leaver).client().games(), leaver + " no longer has the game");
        List<String> leaverSent = world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()).stream()
                .filter(a -> a.from().equals(leaver) && a.kind().equals("DM")).map(a -> a.from()).toList();
        assertEquals(2, leaverSent.size(), "the R, then one \"game not found\" for " + who + "'s move");
        assertEquals("e7-e5", world.player(who).client().notCounted(leaver), who + "'s crossing move is not counted");
    }

    @Then("{word}'s move is shown but not counted")
    public void shownNotCounted(String mover) {
        for (Player p : world.players.values()) {
            Client c = p.client();
            String other = opponent(p.name());
            assertEquals("e7-e5", c.notCounted(other), p.name() + " shows " + mover + "'s move as not counted");
            assertEquals("e2-e4", c.lastMove(other), p.name() + "'s board ends at Rocca's e2-e4");
        }
    }

    /** A game where Rocca (White) has played e2-e4 and Colle e7-e5: Rocca is to move. */
    void startGameIfNone() {
        world.players("Rocca", "Colle");
        if (world.player("Rocca").client().games().isEmpty()) {
            PlaySteps play = new PlaySteps(world);
            play.playingGame("Rocca", "Colle", "Kq", "Rocca");
            play.play("Rocca", "e2-e4");
            world.letMessagesTravel();
            play.play("Colle", "e7-e5");
            world.letMessagesTravel();
        }
    }

    static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
