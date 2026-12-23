package newmusicbuilder.model;

/** The picture chosen for one {@link AppearanceKind}. The paths are only set for custom pictures. */
public final class Appearance {
    public String key = "";
    public boolean custom;
    public boolean dual;
    public String inventory = "";
    public String world = "";
    public String inventoryEmpty = "";
    public String worldEmpty = "";

    public Appearance copy() {
        Appearance copy = new Appearance();
        copy.set(this);
        return copy;
    }

    public void set(Appearance other) {
        key = other.key;
        custom = other.custom;
        dual = other.dual;
        inventory = other.inventory;
        world = other.world;
        inventoryEmpty = other.inventoryEmpty;
        worldEmpty = other.worldEmpty;
    }
}
