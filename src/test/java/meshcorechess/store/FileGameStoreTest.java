package meshcorechess.store;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileGameStoreTest {

    @TempDir
    Path folder;

    @Test
    void savesReadsOverwritesAndDeletesTextFiles() throws Exception {
        FileGameStore store = new FileGameStore(folder.resolve("games"));
        assertEquals(Map.of(), store.loadAll(), "no folder yet");
        store.save("a", "one\n");
        store.save("b", "two\n");
        store.save("a", "one again\n");
        assertEquals(Map.of("a", "one again\n", "b", "two\n"), store.loadAll());
        assertEquals("one again\n", Files.readString(folder.resolve("games/a.txt")), "a plain text file");
        store.delete("b");
        assertEquals(Map.of("a", "one again\n"), store.loadAll());
        try (var files = Files.list(folder.resolve("games"))) {
            assertEquals(List.of("a.txt"), files.map(f -> f.getFileName().toString()).toList(), "no temporary file left");
        }
    }
}
