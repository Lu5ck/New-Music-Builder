package newmusicbuilder.model;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** One entry of the project: an album with two sides, or a list of single songs. */
public final class MediaRow {
    public int id;
    public String name = "New Album";
    /** Singles mode: every song becomes its own item. All songs are in {@link #sideA}. */
    public boolean singles;
    public String coverPath = "";
    public final Map<MediaKind, Boolean> enabled = new EnumMap<>(MediaKind.class);
    /** Separate items for the A and B side instead of one item with every song. */
    public final Map<MediaKind, Boolean> split = new EnumMap<>(MediaKind.class);
    public final List<Track> sideA = new ArrayList<>();
    public final List<Track> sideB = new ArrayList<>();
    public final Map<AppearanceKind, Appearance> appearances = new EnumMap<>(AppearanceKind.class);

    /** Shop prices, or null when that item is not sold. */
    public Integer priceA;
    public Integer priceB;
    public Integer priceFull;

    public MediaRow(int id) {
        this.id = id;
        for (MediaKind kind : MediaKind.values()) {
            enabled.put(kind, true);
            split.put(kind, kind.splitByDefault());
        }
        for (AppearanceKind kind : AppearanceKind.values()) {
            appearances.put(kind, new Appearance());
        }
    }

    public boolean isEnabled(MediaKind kind) {
        return enabled.get(kind);
    }

    /** True when this medium is exported as an A item and a B item. */
    public boolean exportsSplit(MediaKind kind) {
        return !singles && split.get(kind) && !sideA.isEmpty() && !sideB.isEmpty();
    }

    /** The price of the items of a medium for one side, or for the full album when side is null. */
    public Integer priceFor(Side side) {
        if (side == null) {
            return priceFull;
        }
        return side == Side.A ? priceA : priceB;
    }
}
