package newmusicbuilder.assets;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Pictures are referred to by strings: either the path of a file, or {@code asset:<name>} for a
 * picture that comes with the program.
 */
public final class Assets {
    private static final String PREFIX = "asset:";

    private Assets() {}

    public static String reference(String name) {
        return PREFIX + name;
    }

    public static InputStream open(String reference) throws IOException {
        if (!reference.startsWith(PREFIX)) {
            return Files.newInputStream(Path.of(reference));
        }
        InputStream stream = Assets.class.getResourceAsStream("/assets/" + reference.substring(PREFIX.length()));
        if (stream == null) {
            throw new FileNotFoundException(reference);
        }
        return stream;
    }

    public static boolean exists(String reference) {
        if (reference == null || reference.isEmpty()) {
            return false;
        }
        if (reference.startsWith(PREFIX)) {
            return Assets.class.getResource("/assets/" + reference.substring(PREFIX.length())) != null;
        }
        return isFile(reference);
    }

    public static boolean isFile(String path) {
        try {
            return !path.isBlank() && Files.isRegularFile(Path.of(path));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    /** The names of the files in a folder of the bundled assets. */
    static List<String> list(String folder) {
        URL url = Assets.class.getResource("/assets/" + folder);
        if (url == null) {
            throw new IllegalStateException("Missing assets: " + folder);
        }
        try {
            URI uri = url.toURI();
            if (!uri.getScheme().equals("jar")) {
                return names(Path.of(uri));
            }
            try (FileSystem jar = FileSystems.newFileSystem(uri, Map.of())) {
                return names(jar.getPath("/assets/" + folder));
            }
        } catch (IOException | URISyntaxException e) {
            throw new IllegalStateException("Cannot read the assets in " + folder, e);
        }
    }

    private static List<String> names(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }
}
