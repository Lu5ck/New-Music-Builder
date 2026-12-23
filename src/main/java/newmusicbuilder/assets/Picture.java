package newmusicbuilder.assets;

import newmusicbuilder.model.Appearance;
import newmusicbuilder.model.AppearanceKind;

/**
 * A picture set that can be chosen for an {@link AppearanceKind}.
 *
 * @param inventoryEmpty picture of the empty container, or an empty string when it looks the same
 */
public record Picture(
        String key,
        String label,
        AppearanceKind kind,
        Origin origin,
        String inventory,
        String world,
        String inventoryEmpty,
        String worldEmpty) {

    public enum Origin { BUILT_IN, GENERATED, CUSTOM }

    /** Built-in pictures are part of the New Music mod, the others have to be exported. */
    public boolean needsExport() {
        return origin != Origin.BUILT_IN;
    }

    public boolean isDual() {
        return !inventoryEmpty.isEmpty() || !worldEmpty.isEmpty();
    }

    public void applyTo(Appearance appearance) {
        boolean custom = needsExport();
        appearance.key = key;
        appearance.custom = custom;
        appearance.dual = isDual();
        appearance.inventory = custom ? inventory : "";
        appearance.world = custom ? world : "";
        appearance.inventoryEmpty = custom ? inventoryEmpty : "";
        appearance.worldEmpty = custom ? worldEmpty : "";
    }
}
