package newmusicbuilder.export;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.assets.Picture;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.export.ExportPlan.Album;
import newmusicbuilder.export.ExportPlan.Item;
import newmusicbuilder.image.ExportTextures;
import newmusicbuilder.image.Poster;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.Project;

/**
 * Writes every file of the pack except for the audio.
 *
 * <p>{@code 42} holds only the description of the mod. Everything the game loads is in
 * {@code common/media}.
 */
final class PackWriter {
    private static final String[] LANGUAGES = {"CH", "CN", "DE", "EN", "ES", "FR", "JP", "KO", "PL", "PTBR", "RU"};

    private final ExportPlan plan;
    private final Project project;
    private final PictureCatalog catalog;
    private final Path root;
    private final Path modFolder;
    private final Path media;

    PackWriter(ExportPlan plan, PictureCatalog catalog, Path root) {
        this.plan = plan;
        this.project = plan.project;
        this.catalog = catalog;
        this.root = root;
        this.modFolder = root.resolve("Contents/mods").resolve(Names.fileComponent(project.modId, "NewMusicPack"));
        this.media = modFolder.resolve("common/media");
    }

    /** The audio files go here. */
    Path soundFolder() {
        return media.resolve("sound").resolve(plan.moduleId);
    }

    /**
     * @param workshopId ID of the item in the Steam Workshop, or empty when it was never uploaded
     * @return the number of exported textures
     */
    int write(String workshopId) throws IOException {
        List<Item> soldItems = plan.soldItems();
        writeText(modFolder.resolve("42/mod.info"), modInfo(!soldItems.isEmpty()));
        writeText(root.resolve(WorkshopWriter.FILE_NAME), WorkshopWriter.write(plan, workshopId));

        Poster poster = Poster.create(project.posterPath.strip(), project.modName, project.writeNameOnPoster);
        poster.save(root.resolve("preview.png"), 256);
        poster.save(modFolder.resolve("42/poster.png"), 1024);
        ExportTextures.INVENTORY.write(icon(), modFolder.resolve("42/icon.png"));

        Textures textures = new Textures(plan.moduleId);
        ScriptWriter scripts = new ScriptWriter(plan, textures);
        String prefix = "NMB_" + plan.moduleId;
        writeText(media.resolve("scripts/" + prefix + "_Sounds.txt"), scripts.sounds());
        writeText(media.resolve("scripts/" + prefix + "_Items.txt"), scripts.items());
        writeText(media.resolve("scripts/" + prefix + "_Models.txt"), scripts.models());

        Path shared = media.resolve("lua/shared");
        LuaWriter lua = new LuaWriter(plan, textures);
        for (Map.Entry<String, String> file : lua.files().entrySet()) {
            writeText(shared.resolve(file.getKey() + ".lua"), file.getValue());
        }
        writeTranslations(shared.resolve("Translate"), lua.labels());
        if (!soldItems.isEmpty()) {
            writeText(shared.resolve("ShopXItems").resolve(ShopWriter.fileName(plan)), ShopWriter.write(plan, soldItems));
        }
        return textures.write(plan.albums, media.resolve("textures"));
    }

    private String modInfo(boolean hasShopItems) {
        Text text = new Text()
                .line("name=" + project.modName.strip())
                .line("poster=poster.png")
                .line("id=" + project.modId.strip())
                .line("versionMin=42.13")
                .line("icon=icon.png")
                .line("description=Generated with New Music Builder")
                .line("author=" + project.author.strip());
        Set<String> required = modIds(project.parentModId);
        Set<String> shop = hasShopItems ? modIds(project.shopModId) : Set.of();
        required.addAll(shop);
        if (!required.isEmpty()) {
            text.line("require=" + String.join(",", required));
        }
        if (!shop.isEmpty()) {
            // The shop mod clears the list of items when it loads.
            text.line("loadModAfter=\\" + String.join(",\\", shop));
        }
        return text.toString();
    }

    /** Splits a list like the game does, which ignores backslashes but not spaces. */
    private static Set<String> modIds(String list) {
        Set<String> ids = new LinkedHashSet<>();
        for (String id : list.replace("\\", "").split(",")) {
            if (!id.isBlank()) {
                ids.add(id.strip());
            }
        }
        return ids;
    }

    /** The first cassette of the pack. */
    private String icon() {
        for (Album album : plan.albums) {
            Picture picture = album.pictures.get(AppearanceKind.CASSETTE);
            if (album.row.isEnabled(MediaKind.CASSETTE) && Assets.exists(picture.inventory())) {
                return picture.inventory();
            }
        }
        return catalog.builtIn(AppearanceKind.CASSETTE).get(0).inventory();
    }

    private static void writeTranslations(Path folder, Map<String, String> labels) throws IOException {
        Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        String json = gson.toJson(labels) + "\n";
        for (String language : LANGUAGES) {
            Text text = new Text().line("UI_%s = {", language);
            labels.forEach((key, title) -> text.line("    %s = %s,", key, Text.quote(title)));
            text.line("}");
            writeText(folder.resolve(language).resolve("UI_" + language + ".txt"), text.toString());
            writeText(folder.resolve(language).resolve("UI.json"), json);
        }
    }

    private static void writeText(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }
}
