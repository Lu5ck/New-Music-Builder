package newmusicbuilder.model;

import java.util.EnumMap;
import java.util.Map;

/** One song. */
public final class Track {
    public String sourcePath = "";
    public String title = "";
    /** HH:MM:SS, or empty when unknown. */
    public String duration = "";
    /** Shop price in singles mode, or null when the song is not sold. */
    public Integer price;
    /** Pictures of the song's own items in singles mode. */
    public final Map<MediaKind, Appearance> appearances = new EnumMap<>(MediaKind.class);

    public Track() {
        for (MediaKind kind : MediaKind.values()) {
            appearances.put(kind, new Appearance());
        }
    }
}
