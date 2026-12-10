package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

    @When("the client connects to the radio")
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

    @Then("the air log is empty")
    public void theAirLogIsEmpty() {
        assertEquals(List.of(), world.mesh.airLog());
    }
}
