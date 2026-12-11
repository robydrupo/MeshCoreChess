package meshcorechess.steps;

import java.util.LinkedHashSet;
import java.util.Set;

import io.cucumber.java.After;
import meshcorechess.fake.PrivacyCheck;

/** After every scenario: what the clients saved and logged follows the privacy rule (protocol §11, MES-15, MES-19). */
public class PrivacyHook {

    private final World world;

    public PrivacyHook(World world) {
        this.world = world;
    }

    @After
    public void savedFilesAndLogsArePrivate() {
        Set<String> names = new LinkedHashSet<>(world.players.keySet());
        names.addAll(world.scripted.keySet());
        names.add("Giulia");
        world.stores.forEach((player, store) -> store.files()
                .forEach((file, bytes) -> PrivacyCheck.savedFile(player + "/" + file, bytes, names)));
        Set<String> chat = new LinkedHashSet<>();
        world.players.values().forEach(p -> p.client().contacts()
                .forEach(c -> p.client().chat(c.name()).forEach(line -> chat.add(line.text()))));
        PrivacyCheck.logLines(world.logLines, names, chat);
    }
}
