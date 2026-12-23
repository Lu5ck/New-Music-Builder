package newmusicbuilder.model;

/** A playable medium. Every enabled medium of a row becomes its own set of items. */
public enum MediaKind {
    CASSETTE("cassette", "Cassette"),
    VINYL("vinyl", "Vinyl"),
    CD("cd", "CD");

    /** Name used in project files and in the generated Lua. */
    public final String id;
    /** Suffix of item IDs and display names. */
    public final String label;

    MediaKind(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public AppearanceKind playable() {
        return switch (this) {
            case CASSETTE -> AppearanceKind.CASSETTE;
            case VINYL -> AppearanceKind.VINYL;
            case CD -> AppearanceKind.CD;
        };
    }

    public AppearanceKind container() {
        return switch (this) {
            case CASSETTE -> AppearanceKind.CASE;
            case VINYL -> AppearanceKind.JACKET;
            case CD -> AppearanceKind.CD_COVER;
        };
    }

    /** CDs hold a full album by default, the other media have two sides. */
    public boolean splitByDefault() {
        return this != CD;
    }
}
