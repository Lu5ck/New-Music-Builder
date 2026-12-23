package newmusicbuilder.assets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import newmusicbuilder.image.CoverTextures;
import newmusicbuilder.model.Appearance;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.CustomImage;
import newmusicbuilder.model.GeneratedImage;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;

/** All pictures that can be chosen: the built-in ones, those made from covers, and the user's own. */
public final class PictureCatalog {
    /** Built-in containers that have a separate picture for their empty state. */
    private static final Map<String, String> EMPTY_VARIANTS = Map.of(
            "jacket:18", "jacket:18_empty",
            "jacket:19", "jacket:19_empty",
            "jacket:20", "jacket:20_empty",
            "jacket:21", "jacket:21_empty",
            "jacket:_Zomboid", "jacket:_Zomboid_Empty",
            "cd_cover:_Blank", "cd_cover:_Empty");

    /** Used when a row has no valid choice. */
    private static final Map<AppearanceKind, String> DEFAULTS = Map.of(
            AppearanceKind.CASSETTE, "cassette:7",
            AppearanceKind.VINYL, "vinyl:10",
            AppearanceKind.CASE, "case:4",
            AppearanceKind.JACKET, "jacket:4",
            AppearanceKind.CD_COVER, "cd_cover:4");

    private final Map<AppearanceKind, List<Picture>> builtIn = new EnumMap<>(AppearanceKind.class);

    public PictureCatalog() {
        for (AppearanceKind kind : AppearanceKind.values()) {
            builtIn.put(kind, List.copyOf(scan(kind)));
        }
    }

    /** The first picture is the default. */
    public List<Picture> builtIn(AppearanceKind kind) {
        return builtIn.get(kind);
    }

    public List<Picture> available(Project project, AppearanceKind kind) {
        List<Picture> pictures = new ArrayList<>(builtIn.get(kind));
        pictures.addAll(generated(project, kind));
        for (CustomImage image : project.customImages.get(kind)) {
            boolean dual = image.dual && !image.inventoryEmpty.isEmpty() && !image.worldEmpty.isEmpty();
            pictures.add(new Picture(image.key, image.label, kind, Picture.Origin.CUSTOM, image.inventory, image.world,
                    dual ? image.inventoryEmpty : "", dual ? image.worldEmpty : ""));
        }
        return pictures;
    }

    /**
     * The picture an appearance stands for. A custom picture that is no longer listed in the project
     * is still used, because the appearance has its paths. Everything else falls back to the default.
     */
    public Picture resolve(Project project, AppearanceKind kind, Appearance appearance) {
        List<Picture> pictures = available(project, kind);
        for (Picture picture : pictures) {
            if (picture.key().equals(appearance.key)) {
                return picture;
            }
        }
        if (appearance.custom && !appearance.inventory.isEmpty() && !appearance.world.isEmpty()) {
            return new Picture(appearance.key, "", kind, Picture.Origin.CUSTOM, appearance.inventory, appearance.world,
                    appearance.inventoryEmpty, appearance.worldEmpty);
        }
        return pictures.get(0);
    }

    private static List<Picture> generated(Project project, AppearanceKind kind) {
        Set<String> covers = new TreeSet<>();
        for (MediaRow row : project.rows) {
            covers.add(CoverTextures.normalizePath(row.coverPath));
        }
        List<Picture> pictures = new ArrayList<>();
        for (GeneratedImage image : project.generatedImages) {
            if (image.kind == kind && covers.contains(image.coverPath)
                    && Assets.isFile(image.inventory) && Assets.isFile(image.world)) {
                pictures.add(new Picture(
                        image.key, image.label, kind, Picture.Origin.GENERATED, image.inventory, image.world, "", ""));
            }
        }
        pictures.sort(Comparator.comparing(Picture::label, String.CASE_INSENSITIVE_ORDER));
        return pictures;
    }

    // ---------------------------------------------------------------- built-in pictures

    private static List<Picture> scan(AppearanceKind kind) {
        if (kind == AppearanceKind.CD) {
            return List.of(new Picture("cd", "CD", kind, Picture.Origin.BUILT_IN,
                    Assets.reference("Inventory/CD/Item_NM_CD.png"), Assets.reference("World/CD/World_NM_CD.png"), "", ""));
        }
        String folder = switch (kind) {
            case CASSETTE -> "Cassette";
            case VINYL -> "Vinyl";
            case CASE -> "CassetteCase";
            case JACKET -> "VinylJacket";
            default -> "CDCover";
        };
        String prefix = switch (kind) {
            case CASSETTE -> "Item_NM_Cassette";
            case VINYL -> "Item_NM_Vinyl";
            case CASE -> "Item_NM_Case";
            case JACKET -> "Item_NM_Jacket";
            default -> "Item_NM_CDCover";
        };
        Set<String> worldFiles = new TreeSet<>(Assets.list("World/" + folder));
        Map<String, String[]> pairs = new LinkedHashMap<>();
        for (String file : Assets.list("Inventory/" + folder)) {
            if (!file.startsWith(prefix) || !file.endsWith(".png")) {
                continue;
            }
            String variant = file.substring(prefix.length(), file.length() - ".png".length());
            if (variant.startsWith("_") && kind != AppearanceKind.JACKET && kind != AppearanceKind.CD_COVER) {
                continue; // vanilla looks that are not meant for packs
            }
            String worldFile = worldFile(kind, variant, worldFiles);
            if (worldFiles.contains(worldFile)) {
                pairs.put(kind.id + ":" + variant, new String[] {
                    Assets.reference("Inventory/" + folder + "/" + file),
                    Assets.reference("World/" + folder + "/" + worldFile)
                });
            }
        }

        List<Picture> pictures = new ArrayList<>();
        pairs.forEach((key, files) -> {
            if (EMPTY_VARIANTS.containsValue(key)) {
                return;
            }
            String[] empty = pairs.getOrDefault(EMPTY_VARIANTS.getOrDefault(key, ""), new String[] {"", ""});
            String label = key.substring(key.indexOf(':') + 1).replace("_", "");
            pictures.add(new Picture(
                    key, label, kind, Picture.Origin.BUILT_IN, files[0], files[1], empty[0], empty[1]));
        });
        pictures.sort(Comparator
                .comparing((Picture picture) -> !picture.key().equals(DEFAULTS.get(kind)))
                .thenComparingInt(PictureCatalog::number)
                .thenComparing(Picture::key));
        return pictures;
    }

    private static String worldFile(AppearanceKind kind, String variant, Set<String> worldFiles) {
        return switch (kind) {
            case CASSETTE -> "World_NM_Cassette" + (variant.length() == 1 ? "0" : "") + variant + ".png";
            case VINYL -> "World_NM_Vinyl" + variant + ".png";
            case CASE -> "World_NM_CassetteCover" + variant + ".png";
            case JACKET -> {
                if (variant.equals("_Zomboid")) {
                    yield "World_NM_Zomboid_Vinyl.png";
                }
                if (variant.equals("_Zomboid_Empty")) {
                    yield "World_NM_Zomboid_Vinyl_Empty.png";
                }
                if (variant.endsWith("_empty")) {
                    yield "World_NM_Cover" + variant.substring(0, variant.length() - 6) + "_Vinyl_Empty.png";
                }
                String withVinyl = "World_NM_Cover" + variant + "_Vinyl.png";
                yield worldFiles.contains(withVinyl) ? withVinyl : "World_NM_Cover" + variant + ".png";
            }
            default -> "World_NM_CDCover" + variant + ".png";
        };
    }

    private static int number(Picture picture) {
        return picture.label().matches("[0-9]+") ? Integer.parseInt(picture.label()) : Integer.MAX_VALUE;
    }
}
