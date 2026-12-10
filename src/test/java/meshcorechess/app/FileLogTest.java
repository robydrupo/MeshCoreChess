package meshcorechess.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileLogTest {

    @TempDir
    Path folder;

    @Test
    void appendsLinesAndKeepsOneOlderFileWhenFull() throws Exception {
        Path file = folder.resolve("logs/client.log");
        FileLog log = new FileLog(file, 40);
        log.line("1 link opened");
        log.line("2 to radio code 22 size 2");
        assertEquals(List.of("1 link opened", "2 to radio code 22 size 2"), Files.readAllLines(file));
        log.line("3 link closed"); // over 40 bytes: the file moves to client.log.1 and starts again
        assertEquals(List.of("3 link closed"), Files.readAllLines(file));
        assertEquals(List.of("1 link opened", "2 to radio code 22 size 2"),
                Files.readAllLines(folder.resolve("logs/client.log.1")));
        log.line("4 link opened");
        log.line("5 link failed with a longer line");
        assertTrue(Files.size(folder.resolve("logs/client.log.1")) <= 40 + 40, "one older copy only");
    }
}
