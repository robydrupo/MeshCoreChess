package meshcorechess.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

import meshcorechess.client.Log;

/**
 * The log as a text file: when the next line would take it over {@code maxBytes}, it becomes {@code <name>.1}
 * (replacing the older one) and a new file starts. The client writes codes, sizes and timings only. A log that
 * cannot be written is skipped: the game goes on.
 */
public final class FileLog implements Log {

    private final Path file;
    private final Path older;
    private final long maxBytes;

    public FileLog(Path file, long maxBytes) {
        this.file = file;
        this.older = file.resolveSibling(file.getFileName() + ".1");
        this.maxBytes = maxBytes;
    }

    @Override
    public synchronized void line(String line) {
        byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
        try {
            Files.createDirectories(file.getParent());
            if (Files.exists(file) && Files.size(file) + bytes.length > maxBytes) {
                Files.move(file, older, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.write(file, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            // no log is better than no game
        }
    }
}
