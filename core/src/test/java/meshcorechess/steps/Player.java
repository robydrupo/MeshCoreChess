package meshcorechess.steps;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;

/** One player in a scenario: a fake radio and the client connected to it. */
record Player(String name, FakeRadio radio, Client client) {
}
