package meshcorechess.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Saved games as UTF-8 text files, {@code <name>.txt}, in one folder. A save is written whole, then moved in place. */
public final class FileGameStore implements GameStore {

    private static final String SUFFIX = ".txt";

    private final Path folder;

    public FileGameStore(Path folder) {
        this.folder = folder;
    }

    @Override
    public void save(String name, String text) {
        try {
            Files.createDirectories(folder);
            Path tmp = folder.resolve(name + SUFFIX + ".tmp");
            try (FileChannel c = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                c.write(java.nio.ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)));
                c.force(true);
            }
            Files.move(tmp, folder.resolve(name + SUFFIX), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(String name) {
        try {
            Files.deleteIfExists(folder.resolve(name + SUFFIX));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Map<String, String> loadAll() {
        Map<String, String> games = new TreeMap<>();
        if (!Files.isDirectory(folder)) {
            return games;
        }
        try (Stream<Path> files = Files.list(folder)) {
            for (Path f : (Iterable<Path>) files::iterator) {
                String file = f.getFileName().toString();
                if (file.endsWith(SUFFIX)) {
                    games.put(file.substring(0, file.length() - SUFFIX.length()), new String(Files.readAllBytes(f), StandardCharsets.UTF_8));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return games;
    }
}
