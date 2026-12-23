package newmusicbuilder.export;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers what the songs in an exported pack were made from, so that the next export of the same
 * pack only has to convert the new and changed ones.
 */
final class PreviousAudio {
    private static final Gson GSON = new Gson();

    private record Entry(String source, long size) {}

    private final Path indexFile;
    private final Path soundFolder;
    private final Map<String, Path> previous = new HashMap<>();
    private final Map<String, Entry> current = new ConcurrentHashMap<>();

    /** @param soundFolder where the pack has its songs after the export */
    PreviousAudio(Path stateFolder, Path soundFolder) {
        this.indexFile = stateFolder.resolve("audio").resolve(Names.sha1(soundFolder.toString()) + ".json");
        this.soundFolder = soundFolder;
        try {
            Map<String, Entry> entries =
                    GSON.fromJson(Files.readString(indexFile), new TypeToken<Map<String, Entry>>() {}.getType());
            for (Map.Entry<String, Entry> entry : entries.entrySet()) {
                Path file = soundFolder.resolve(entry.getKey());
                if (Files.isRegularFile(file) && Files.size(file) == entry.getValue().size()) {
                    previous.put(entry.getValue().source(), file);
                }
            }
        } catch (IOException | JsonParseException | NullPointerException e) {
            // Without a usable index everything is converted again.
        }
    }

    /** Identifies a source file and the settings it is converted with. */
    static String describe(Path source, String settings) throws IOException {
        return source + "|" + Files.getLastModifiedTime(source).toMillis() + "|" + Files.size(source) + "|" + settings;
    }

    /** The song from the last export, or null when it has to be converted. */
    Path find(String description) {
        return previous.get(description);
    }

    void add(String description, String file, long size) {
        current.put(file, new Entry(description, size));
    }

    void save() throws IOException {
        Files.createDirectories(indexFile.getParent());
        Files.writeString(indexFile, GSON.toJson(new TreeMap<>(current)));
    }
}
