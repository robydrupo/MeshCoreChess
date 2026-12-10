package meshcorechess.app;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/** Where the app keeps saved games and its log, the usual place on each system. */
public final class AppFolder {

    private AppFolder() {
    }

    public static Path forThisSystem() {
        return of(System.getProperty("os.name"), System.getProperty("user.home"), System.getenv());
    }

    static Path of(String osName, String home, Map<String, String> env) {
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.startsWith("mac")) {
            return Path.of(home, "Library", "Application Support", "MeshCore Chess");
        }
        if (os.startsWith("windows")) {
            String appData = env.getOrDefault("APPDATA", Path.of(home, "AppData", "Roaming").toString());
            return Path.of(appData, "MeshCore Chess");
        }
        String data = env.get("XDG_DATA_HOME");
        return data == null || data.isBlank() ? Path.of(home, ".local", "share", "meshcore-chess")
                : Path.of(data, "meshcore-chess");
    }
}
