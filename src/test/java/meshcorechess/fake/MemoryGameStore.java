package meshcorechess.fake;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

import meshcorechess.store.GameStore;

/** Saved games kept as bytes in memory: they outlive the client, as files would. */
public final class MemoryGameStore implements GameStore {

    private final Map<String, byte[]> files = new TreeMap<>();

    @Override
    public void save(String name, String text) {
        files.put(name, text.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void delete(String name) {
        files.remove(name);
    }

    @Override
    public Map<String, String> loadAll() {
        Map<String, String> all = new TreeMap<>();
        files.forEach((name, bytes) -> all.put(name, new String(bytes, StandardCharsets.UTF_8)));
        return all;
    }

    /** The bytes of every saved file, as they would be on disk. */
    public Map<String, byte[]> files() {
        return Map.copyOf(files);
    }
}
