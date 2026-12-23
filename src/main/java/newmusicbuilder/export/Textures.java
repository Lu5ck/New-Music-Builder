package newmusicbuilder.export;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.assets.Picture;
import newmusicbuilder.export.ExportPlan.Album;
import newmusicbuilder.image.CoverTextures;
import newmusicbuilder.image.ExportTextures;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.MediaKind;

/**
 * Names and exports the textures.
 *
 * <p>Built-in pictures are part of the New Music mod and only referred to. All others are written
 * into the pack. Single songs that use the same picture share one texture.
 */
final class Textures {
    private final String moduleId;

    Textures(String moduleId) {
        this.moduleId = moduleId;
    }

    /** Value for {@code Icon =} in an item script. */
    String icon(Album album, AppearanceKind kind, boolean empty) {
        Picture picture = album.pictures.get(kind);
        if (picture.needsExport()) {
            return "NM_" + inventoryPrefix(kind) + suffix(album, picture.inventory(), empty && hasEmptyInventory(picture));
        }
        String path = empty && !picture.inventoryEmpty().isEmpty() ? picture.inventoryEmpty() : picture.inventory();
        return Names.stem(path).replaceFirst("^Item_", "");
    }

    /** Name of the texture on the model of an item. */
    String model(Album album, AppearanceKind kind, boolean empty) {
        Picture picture = album.pictures.get(kind);
        if (picture.needsExport()) {
            return "World_NM_" + worldPrefix(kind) + suffix(album, picture.world(), empty && hasEmptyWorld(picture));
        }
        return Names.stem(empty && !picture.worldEmpty().isEmpty() ? picture.worldEmpty() : picture.world());
    }

    static String folder(AppearanceKind kind) {
        return switch (kind.media) {
            case CASSETTE -> "WorldItems/Cassette";
            case VINYL -> "WorldItems/Vinyl";
            case CD -> "WorldItems/CD";
        };
    }

    /** The texture that the game shows as cover: the cover image, or else the jacket. */
    String cover(Album album) {
        if (exportsCoverImage(album)) {
            return coverImage(album);
        }
        AppearanceKind kind = coverKind(album);
        return folder(kind) + "/" + model(album, kind, false);
    }

    private static AppearanceKind coverKind(Album album) {
        return album.isSingle() ? AppearanceKind.VINYL : AppearanceKind.JACKET;
    }

    private static boolean exportsCoverImage(Album album) {
        String cover = album.row.coverPath;
        return !cover.isBlank() && !sameFile(cover, album.pictures.get(coverKind(album)).world());
    }

    private String coverImage(Album album) {
        return "WorldItems/Vinyl/HR/World_NM_Cover" + suffix(album, album.row.coverPath, false);
    }

    // ---------------------------------------------------------------- export

    private record Texture(String source, ExportTextures format) {}

    /** @return the number of files written */
    int write(List<Album> albums, Path texturesFolder) throws IOException {
        Map<String, Texture> textures = new LinkedHashMap<>();
        for (Album album : albums) {
            for (MediaKind media : album.media()) {
                collect(textures, album, media.playable());
                if (!album.isSingle()) {
                    collect(textures, album, media.container());
                }
            }
            // The cover may come from a medium that is switched off.
            AppearanceKind coverKind = coverKind(album);
            Picture coverPicture = album.pictures.get(coverKind);
            if (coverPicture.needsExport()) {
                textures.putIfAbsent(folder(coverKind) + "/" + model(album, coverKind, false),
                        new Texture(coverPicture.world(), worldFormat(coverKind)));
            }
            if (exportsCoverImage(album)) {
                textures.putIfAbsent(coverImage(album), new Texture(album.row.coverPath, ExportTextures.WORLD_LARGE));
            }
        }
        for (Map.Entry<String, Texture> entry : textures.entrySet()) {
            String source = entry.getValue().source();
            if (!Assets.exists(source)) {
                throw new FileNotFoundException("This picture is missing: " + source);
            }
            entry.getValue().format().write(source, texturesFolder.resolve(entry.getKey() + ".png"));
        }
        return textures.size();
    }

    private void collect(Map<String, Texture> textures, Album album, AppearanceKind kind) {
        Picture picture = album.pictures.get(kind);
        if (!picture.needsExport()) {
            return;
        }
        textures.putIfAbsent("Item_" + icon(album, kind, false), new Texture(picture.inventory(), ExportTextures.INVENTORY));
        textures.putIfAbsent(folder(kind) + "/" + model(album, kind, false), new Texture(picture.world(), worldFormat(kind)));
        if (hasEmptyInventory(picture)) {
            textures.putIfAbsent("Item_" + icon(album, kind, true),
                    new Texture(picture.inventoryEmpty(), ExportTextures.INVENTORY));
        }
        if (hasEmptyWorld(picture)) {
            textures.putIfAbsent(folder(kind) + "/" + model(album, kind, true),
                    new Texture(picture.worldEmpty(), worldFormat(kind)));
        }
    }

    private static ExportTextures worldFormat(AppearanceKind kind) {
        return switch (kind) {
            case CASSETTE -> ExportTextures.WORLD_CASSETTE;
            case JACKET -> ExportTextures.WORLD_LARGE;
            default -> ExportTextures.WORLD;
        };
    }

    // ---------------------------------------------------------------- names

    private String suffix(Album album, String source, boolean empty) {
        String owner = album.isSingle() ? "Shared_" + Names.sha1(identity(source)).substring(0, 12) : album.id;
        return "_" + moduleId + "_" + owner + (empty ? "_Empty" : "");
    }

    private static String inventoryPrefix(AppearanceKind kind) {
        return switch (kind) {
            case CASSETTE -> "Cassette";
            case VINYL -> "Vinyl";
            case CD -> "CD";
            case CASE -> "Case";
            case JACKET -> "Jacket";
            case CD_COVER -> "CDCover";
        };
    }

    private static String worldPrefix(AppearanceKind kind) {
        return switch (kind) {
            case CASE -> "CassetteCover";
            case JACKET -> "Cover";
            default -> inventoryPrefix(kind);
        };
    }

    private static boolean hasEmptyInventory(Picture picture) {
        return !picture.inventoryEmpty().isEmpty() && !sameFile(picture.inventoryEmpty(), picture.inventory());
    }

    private static boolean hasEmptyWorld(Picture picture) {
        return !picture.worldEmpty().isEmpty() && !sameFile(picture.worldEmpty(), picture.world());
    }

    private static boolean sameFile(String a, String b) {
        return identity(a).equals(identity(b));
    }

    private static String identity(String path) {
        return CoverTextures.normalizePath(path).replace('\\', '/').toLowerCase(Locale.ROOT);
    }
}
