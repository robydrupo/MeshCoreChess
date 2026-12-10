package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.client.Client;
import meshcorechess.client.GameView;
import meshcorechess.client.InviteView;
import meshcorechess.game.GameMessage.Colour;

/** Steps about starting a game. Thin adapter: scenario words → client API and fake radios. */
public final class StartSteps {

    private final World world;

    public StartSteps(World world) {
        this.world = world;
    }

    @Given("{word} and {word} are contacts of each other")
    public void areContacts(String a, String b) {
        world.players(a, b);
    }

    @When("{word} invites {word} and chooses {word}")
    public void invitesAndChooses(String who, String whom, String colour) {
        world.player(who).client().invite(whom, colour(colour));
        world.letMessagesTravel();
    }

    @When("{word} invites {word}")
    public void invites(String who, String whom) {
        invitesAndChooses(who, whom, "White"); // the colour does not matter here
    }

    @Given("{word} has invited {word}")
    public void hasInvited(String who, String whom) {
        invites(who, whom);
        assertEquals(List.of(whom), world.player(who).client().invitesSent());
    }

    @When("{int} hours pass without an answer")
    public void hoursPass(int hours) {
        world.scheduler.advance(hours * 3_600_000L);
    }

    @Then("{word}'s invite is closed")
    public void inviteIsClosed(String who) {
        assertEquals(List.of(), world.player(who).client().invitesSent());
    }

    @Then("if {word} accepts later, {word} sees {string}")
    public void ifAcceptsLater(String who, String sameWho, String text) {
        accepts(who);
        sees(sameWho, text);
    }

    @When("{word} and {word} invite each other before either invite arrives")
    public void inviteEachOther(String a, String b) {
        world.player(a).client().invite(b, Colour.WHITE);
        world.player(b).client().invite(a, Colour.WHITE);
        world.letMessagesTravel();
    }

    @Then("exactly one game starts")
    public void exactlyOneGameStarts() {
        // the invite that wins the crossing (protocol §8.1) is shown to its invitee, who accepts it
        List<Player> asked = world.players.values().stream().filter(p -> !p.client().invites().isEmpty()).toList();
        assertEquals(1, asked.size(), "exactly one player is asked to accept");
        accepts(asked.get(0).name());
        for (Player p : world.players.values()) {
            assertEquals(1, p.client().games().size(), p.name() + "'s games");
            assertEquals(List.of(), p.client().invitesSent(), p.name() + "'s open invites");
            assertEquals(List.of(), p.client().invites(), p.name() + "'s invites to answer");
        }
    }

    @Then("both see the same colours")
    public void bothSeeTheSameColours() {
        List<Colour> colours = world.players.values().stream().map(p -> p.client().games().get(0).yourColour())
                .toList();
        assertEquals(2, colours.stream().distinct().count(), "one White, one Black: " + colours);
    }

    @Given("{word} and {word} are playing a game")
    public void arePlaying(String a, String b) {
        invites(a, b);
        accepts(b);
        assertEquals(1, world.player(a).client().games().size(), a + " has the game");
    }

    @When("{word} invites {word} again")
    public void invitesAgain(String who, String whom) {
        invites(who, whom);
    }

    @Given("{word}'s client speaks another protocol version")
    public void speaksAnotherVersion(String who) {
        // a client of another version answers our invite with "X GG v" (protocol §3.3, §8.1)
        world.scripts.put(who, (from, text) -> text.startsWith("~I") ? "~X" + text.substring(2, 4) + "v" : null);
    }

    @Given("{word}'s radio does not have {word} as a contact")
    public void doesNotHaveAsContact(String who, String whom) {
        world.missingContacts.add(who + ">" + whom);
    }

    @Then("{word} cannot invite {word}, and sees why")
    public void cannotInvite(String who, String whom) {
        Player p = world.player(who);
        p.client().invite(whom, Colour.WHITE);
        world.letMessagesTravel();
        assertEquals(List.of(), p.client().invitesSent());
        sees(who, whom + " is not in your radio's contacts");
        assertEquals(List.of(), world.mesh.airLog(), "nothing on air");
    }

    @When("{word} declines")
    public void declines(String who) {
        Player p = world.player(who);
        p.client().decline(p.client().invites().get(0).from());
        world.letMessagesTravel();
    }

    /**
     * A notice on screen, or the state of the player's last move (MES-9, owner's OK). As a Given with no game yet,
     * "Your board differs from X's" first sets that situation up (MES-13, owner's OK).
     */
    @Then("{word} sees {string}")
    public void sees(String who, String text) {
        if (world.players.isEmpty() && text.startsWith("Your board differs from ")) {
            // as a Given (no game yet): set the situation up (MES-13, owner's OK)
            new ResyncSteps(world).receivesIllegalMove(who, who);
        }
        Client c = world.player(who).client();
        List<String> notices = c.notices();
        String moveState = c.games().isEmpty() || c.myMoveState(c.games().get(0).opponent()) == null ? null
                : c.myMoveState(c.games().get(0).opponent()).label();
        assertTrue(notices.contains(text) || text.equals(moveState),
                who + " sees " + notices + ", last move: " + moveState);
    }

    /** Accepts the open draw offer if there is one (MES-11, owner's OK), else the one invite. */
    @When("{word} accepts")
    public void accepts(String who) {
        Player p = world.player(who);
        String opponent = other(who);
        if (!p.client().games().isEmpty() && p.client().drawOffered(opponent)) {
            p.client().acceptDraw(opponent);
            world.letMessagesTravel();
            return;
        }
        List<InviteView> invites = p.client().invites();
        assertEquals(1, invites.size(), who + " has one invite to answer");
        p.client().accept(invites.get(0).from());
        world.letMessagesTravel();
    }

    @Then("both see a new game, {word} plays {word}")
    public void bothSeeANewGame(String who, String colour) {
        Colour c = colour(colour);
        for (Player p : world.players.values()) {
            List<GameView> games = p.client().games();
            assertEquals(1, games.size(), p.name() + "'s games");
            GameView g = games.get(0);
            Colour expected = p.name().equals(who) ? c : (c == Colour.WHITE ? Colour.BLACK : Colour.WHITE);
            assertEquals(expected, g.yourColour(), p.name() + "'s colour");
            assertEquals(other(p.name()), g.opponent(), p.name() + "'s opponent");
        }
    }

    /** As a Given (no game yet) it sets up a game where {@code who} is to move; as a Then it checks the turn. */
    @Then("it is {word}'s turn")
    public void itIsTurn(String who) {
        if (world.players.isEmpty() || world.players.values().iterator().next().client().games().isEmpty()) {
            new PlaySteps(world).setUpTurn(who);
            return;
        }
        for (Player p : world.players.values()) {
            assertEquals(p.name().equals(who), p.client().games().get(0).yourTurn(), p.name() + "'s turn");
        }
        assertTrue(true);
    }

    private String other(String name) {
        return world.players.keySet().stream().filter(n -> !n.equals(name)).findFirst().orElseThrow();
    }

    private static Colour colour(String word) {
        return Colour.valueOf(word.toUpperCase(Locale.ROOT));
    }
}
