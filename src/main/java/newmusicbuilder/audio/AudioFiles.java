package newmusicbuilder.audio;

import java.util.Set;
import newmusicbuilder.export.Names;
import newmusicbuilder.model.Track;

/** The songs that can be added to a project. */
public final class AudioFiles {
    public static final Set<String> EXTENSIONS = Set.of(".ogg", ".mp3", ".wav", ".flac", ".m4a", ".aac", ".wma");

    private AudioFiles() {}

    public static boolean isSupported(String path) {
        return EXTENSIONS.contains(Names.extension(path));
    }

    public static boolean isOgg(String path) {
        return Names.extension(path).equals(".ogg");
    }

    /** The length of a song in seconds, or 0 when it is unknown. */
    public static int seconds(Track track) {
        if (!track.duration.matches("\\d+:\\d\\d:\\d\\d")) {
            return 0;
        }
        String[] parts = track.duration.split(":");
        return Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60 + Integer.parseInt(parts[2]);
    }
}
