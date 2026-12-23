package newmusicbuilder.model;

/** Everything that has its own picture: the three media and their containers. */
public enum AppearanceKind {
    CASSETTE("cassette", "Cassette", MediaKind.CASSETTE),
    VINYL("vinyl", "Vinyl", MediaKind.VINYL),
    CD("cd", "CD", MediaKind.CD),
    CASE("case", "Case", MediaKind.CASSETTE),
    JACKET("jacket", "Jacket", MediaKind.VINYL),
    CD_COVER("cd_cover", "CD Case", MediaKind.CD);

    public final String id;
    public final String label;
    public final MediaKind media;

    AppearanceKind(String id, String label, MediaKind media) {
        this.id = id;
        this.label = label;
        this.media = media;
    }

    /** Containers can look different when they are empty. */
    public boolean isContainer() {
        return ordinal() >= CASE.ordinal();
    }

    public static AppearanceKind byId(String id) {
        for (AppearanceKind kind : values()) {
            if (kind.id.equals(id)) {
                return kind;
            }
        }
        return null;
    }
}
