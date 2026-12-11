package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.client.Client;
import meshcorechess.client.Contact;
import meshcorechess.fake.FakeRadio;

/** Steps about connecting to the radio. Thin adapter: scenario words → client API and fake radio. */
public final class ConnectSteps {

    private final World world;

    public ConnectSteps(World world) {
        this.world = world;
    }

    @Given("a radio with contacts {string} and {string}")
    public void aRadioWithContacts(String first, String second) {
        world.radio = new FakeRadio("Player", world.scheduler, world.mesh);
        world.radio.addContact(first);
        world.radio.addContact(second);
    }

    @Given("a radio whose firmware is older than the client needs")
    public void aRadioWithOldFirmware() {
        world.radio = new FakeRadio("Player", world.scheduler, world.mesh);
        world.radio.setFirmwareVersion(7); // companion 1.7.3; the client needs 8 (owner's choice, MES-4)
    }

    @Given("the radio is already connected to another app")
    public void theRadioIsBusy() {
        world.radio = new FakeRadio("Player", world.scheduler, world.mesh);
        world.radio.busyFor(Integer.MAX_VALUE);
    }

    @When("the client connects to the radio")
    @When("the client tries to connect")
    public void theClientConnects() {
        world.client = new Client(world.radio.link(), world.scheduler);
        world.client.connect();
        world.scheduler.runUntilIdle();
    }

    @Then("the client lists the contacts {string} and {string}")
    public void theClientListsTheContacts(String first, String second) {
        List<String> names = world.client.contacts().stream().map(Contact::name).toList();
        assertEquals(List.of(first, second), names);
    }

    @Then("the player sees {string}")
    public void thePlayerSees(String text) {
        assertEquals(text, world.client.status());
    }

    @Then("no game can be started")
    public void noGameCanBeStarted() {
        assertFalse(world.client.canStartGame());
    }

    @Then("the client tries again later")
    public void theClientTriesAgainLater() {
        int before = world.radio.connectionAttempts();
        world.scheduler.advance(60_000);
        assertTrue(world.radio.connectionAttempts() > before, "no new connection attempt within a minute");
    }

    @Then("the air log is empty")
    public void theAirLogIsEmpty() {
        assertEquals(List.of(), world.mesh.airLog());
    }
}
