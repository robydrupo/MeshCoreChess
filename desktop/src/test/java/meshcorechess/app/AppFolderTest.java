package meshcorechess.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;

class AppFolderTest {

    @Test
    void theUsualPlaceOnEachSystem() {
        assertEquals(Path.of("/Users/r/Library/Application Support/MeshCore Chess"),
                AppFolder.of("Mac OS X", "/Users/r", Map.of()));
        assertEquals(Path.of("C:\\Users\\r\\AppData\\Roaming", "MeshCore Chess"),
                AppFolder.of("Windows 11", "C:\\Users\\r", Map.of("APPDATA", "C:\\Users\\r\\AppData\\Roaming")));
        assertEquals(Path.of("/home/r/.local/share/meshcore-chess"), AppFolder.of("Linux", "/home/r", Map.of()));
        assertEquals(Path.of("/data/meshcore-chess"),
                AppFolder.of("Linux", "/home/r", Map.of("XDG_DATA_HOME", "/data")), "XDG_DATA_HOME when set");
    }
}
