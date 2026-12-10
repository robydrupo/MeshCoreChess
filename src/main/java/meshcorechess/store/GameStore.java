package meshcorechess.store;

import java.util.Map;

/**
 * Where saved games live (protocol §7.3, §11): one text per game, by name. The file store and the tests' in-memory
 * store both implement it; nothing above this interface knows which one it talks to. Calls come from the client's
 * scheduler, one at a time.
 */
public interface GameStore {

    /** Writes the game's text; when this returns, it survives a crash. */
    void save(String name, String text);

    void delete(String name);

    /** Every saved game, by name. */
    Map<String, String> loadAll();

    /** A store that keeps nothing. */
    static GameStore none() {
        return new GameStore() {
            @Override
            public void save(String name, String text) {
            }

            @Override
            public void delete(String name) {
            }

            @Override
            public Map<String, String> loadAll() {
                return Map.of();
            }
        };
    }
}
