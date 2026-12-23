package newmusicbuilder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Where the program keeps its own files. */
public final class AppDirs {
    private static final String OS = System.getProperty("os.name").toLowerCase(Locale.ROOT);

    private AppDirs() {}

    public static boolean isWindows() {
        return OS.startsWith("windows");
    }

    public static boolean isMac() {
        return OS.startsWith("mac");
    }

    /** Not shared with the Python version, which uses the folder NewMusicBuilder. */
    public static Path state() {
        String override = System.getProperty("nmb.home", "");
        Path home = Path.of(System.getProperty("user.home"));
        Path folder;
        if (!override.isEmpty()) {
            folder = Path.of(override);
        } else if (isWindows()) {
            folder = fromEnvironment("LOCALAPPDATA", home.resolve("AppData/Local"));
        } else if (isMac()) {
            folder = home.resolve("Library/Application Support");
        } else {
            folder = fromEnvironment("XDG_DATA_HOME", home.resolve(".local/share"));
        }
        folder = override.isEmpty() ? folder.resolve("NewMusicBuilderJava") : folder;
        try {
            return Files.createDirectories(folder);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create " + folder, e);
        }
    }

    public static Path generatedTextures() {
        return state().resolve("Generated Textures");
    }

    /** Where the installed Python version keeps unsaved work, or null when there is none. */
    public static Path originalSession() {
        Path data = fromEnvironment("LOCALAPPDATA", null);
        Path file = data == null ? null : data.resolve("NewMusicBuilder/workspace/last_session.json");
        return file != null && Files.isRegularFile(file) ? file : null;
    }

    private static Path fromEnvironment(String variable, Path fallback) {
        String value = System.getenv(variable);
        return value == null || value.isBlank() ? fallback : Path.of(value);
    }

    /** The Workshop folder of Project Zomboid, or null when it is not in one of the usual places. */
    public static Path findWorkshopFolder() {
        Path home = Path.of(System.getProperty("user.home"));
        for (String parent : new String[] {
            "", "Documents", "OneDrive/Documents", "OneDrive", "Saved Games", "My Documents"
        }) {
            Path folder = home.resolve(parent).resolve("Zomboid/Workshop");
            if (Files.isDirectory(folder)) {
                return folder.normalize();
            }
        }
        return null;
    }
}
