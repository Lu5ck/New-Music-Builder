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
import java.util.regex.Pattern;

/**
 * Remembers what the songs in an exported pack were made from, so that the next export of the same
 * pack only has to convert the new and changed ones, and keeps songs whose source file is gone.
 */
final class PreviousAudio {
    /** Settings of songs that were .ogg files already and have been copied. */
    static final String COPIED = "copied";

    private static final Gson GSON = new Gson();
    /** What {@link #describe} puts behind the path. */
    private static final Pattern DETAILS = Pattern.compile("\\|-?\\d+\\|\\d+\\|(\\d+\\|\\w+|" + COPIED + ")$");

    /** @param source description of the source file */
    private record Entry(String source, long size) {}

    /** A song in the last export, with the description of what it was made from. */
    record Kept(String description, Path file) {}

    private final Path indexFile;
    private final Path soundFolder;
    private final Map<String, Path> previous = new HashMap<>();
    private final Map<String, Kept> previousByPath = new HashMap<>();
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
                    String description = entry.getValue().source();
                    previous.put(description, file);
                    previousByPath.put(DETAILS.matcher(description).replaceFirst(""), new Kept(description, file));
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

    /**
     * The song that the last export made from this file, or null. For files that are gone: it cannot
     * tell whether the file or the settings have changed since then.
     */
    Kept findByPath(Path source) {
        return previousByPath.get(source.toString());
    }

    void add(String description, String file, long size) {
        current.put(file, new Entry(description, size));
    }

    void save() throws IOException {
        Files.createDirectories(indexFile.getParent());
        Files.writeString(indexFile, GSON.toJson(new TreeMap<>(current)));
    }
}
