package newmusicbuilder.project;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import newmusicbuilder.export.Names;
import newmusicbuilder.model.Appearance;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.Compression;
import newmusicbuilder.model.CustomImage;
import newmusicbuilder.model.GeneratedImage;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Track;

/**
 * Reads and writes {@code .nmbproj.json} files.
 *
 * <p>The names match the project files of the Python version, so its projects can be opened. Only
 * files of this version contain {@code shop_mod_id}. Missing or damaged values fall back to their
 * defaults.
 */
public final class ProjectJson {
    public static final String EXTENSION = ".nmbproj.json";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private ProjectJson() {}

    /**
     * A project that was read from a file.
     *
     * @param foreign true when the file belongs to the Python version. That program would lose the
     *     prices, or its last session, so the file must not be overwritten.
     */
    public record Opened(Project project, boolean foreign) {}

    /** Reads project files, and the {@code last_session.json} in which the Python version keeps unsaved work. */
    public static Opened open(Path file) throws IOException {
        JsonElement element;
        try {
            element = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
        } catch (JsonParseException e) {
            throw new IOException("The project file is damaged: " + file, e);
        }
        JsonObject json = element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
        boolean session = json.has("project");
        if (session) {
            json = object(json, "project");
        }
        if (json.get("media_rows") == null || !json.get("media_rows").isJsonArray()) {
            throw new IOException("This is not a New Music Builder project: " + file);
        }
        return new Opened(fromJson(json), session || !json.has("shop_mod_id"));
    }

    public static Project load(Path file) throws IOException {
        return open(file).project();
    }

    public static void save(Project project, Path file) throws IOException {
        write(file, toJson(project));
    }

    public static Project copy(Project project) {
        return fromJson(toJson(project));
    }

    /** Writes through a temporary file, so that a crash cannot leave half a file behind. */
    static void write(Path file, JsonElement json) throws IOException {
        Path folder = file.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path temporary = Files.createTempFile(folder, ".nmb", ".tmp");
        try {
            Files.writeString(temporary, GSON.toJson(json) + "\n", StandardCharsets.UTF_8);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    // ---------------------------------------------------------------- writing

    static JsonObject toJson(Project project) {
        JsonObject json = new JsonObject();
        json.addProperty("schema_version", 1);
        json.addProperty("mod_name", project.modName);
        json.addProperty("mod_id", project.modId);
        json.addProperty("parent_mod_id", project.parentModId);
        json.addProperty("shop_mod_id", project.shopModId);
        json.addProperty("author", project.author);
        json.addProperty("workshop_poster_path", project.posterPath);
        json.addProperty("write_mod_name_on_poster", project.writeNameOnPoster);
        json.addProperty("workshop_output_folder", project.workshopFolder);
        json.addProperty("sample_rate", project.sampleRate);
        json.addProperty("compression_quality", project.compression.level);
        json.addProperty("reencode_existing_ogg", project.reencodeOgg);
        json.addProperty("automatic_textures_enabled", project.automaticTextures);

        JsonArray rows = new JsonArray();
        project.rows.forEach(row -> rows.add(rowToJson(row)));
        json.add("media_rows", rows);

        JsonObject customImages = new JsonObject();
        project.customImages.forEach((kind, images) -> {
            if (images.isEmpty()) {
                return;
            }
            JsonArray array = new JsonArray();
            for (CustomImage image : images) {
                JsonObject entry = new JsonObject();
                entry.addProperty("key", image.key);
                entry.addProperty("label", image.label);
                entry.addProperty("sprite_mode", image.dual ? "dual" : "single");
                entry.addProperty("inventory_full", image.inventory);
                entry.addProperty("world_full", image.world);
                entry.addProperty("inventory_empty", image.inventoryEmpty);
                entry.addProperty("world_empty", image.worldEmpty);
                array.add(entry);
            }
            customImages.add(kind.id, array);
        });
        json.add("custom_assets", customImages);

        JsonArray generatedImages = new JsonArray();
        for (GeneratedImage image : project.generatedImages) {
            JsonObject entry = new JsonObject();
            entry.addProperty("kind", image.kind.id);
            entry.addProperty("cover_path", image.coverPath);
            entry.addProperty("asset_key", image.key);
            entry.addProperty("label", image.label);
            entry.addProperty("inventory_full", image.inventory);
            entry.addProperty("world_full", image.world);
            entry.addProperty("source_name", image.sourceName);
            generatedImages.add(entry);
        }
        json.add("generated_assets", generatedImages);
        return json;
    }

    private static JsonObject rowToJson(MediaRow row) {
        JsonObject json = new JsonObject();
        json.addProperty("row_id", row.id);
        json.addProperty("media_name", row.name);
        json.addProperty("row_mode", row.singles ? "singles" : "mixtape");
        json.addProperty("cover_path", row.coverPath);
        addPrices(json, row.prices);

        JsonObject enabled = new JsonObject();
        JsonObject modes = new JsonObject();
        for (MediaKind kind : MediaKind.values()) {
            enabled.addProperty(kind.id, row.enabled.get(kind));
            modes.addProperty(kind.id, row.split.get(kind) ? "split" : "single");
        }
        json.add("enabled_media", enabled);
        json.add("media_modes", modes);
        json.add("tracks_a", tracksToJson(row.sideA));
        json.add("tracks_b", tracksToJson(row.sideB));

        JsonObject appearances = new JsonObject();
        row.appearances.forEach((kind, appearance) -> appearances.add(kind.id, appearanceToJson(kind.id, appearance)));
        json.add("appearances", appearances);
        return json;
    }

    private static JsonArray tracksToJson(List<Track> tracks) {
        JsonArray array = new JsonArray();
        for (Track track : tracks) {
            JsonObject json = new JsonObject();
            json.addProperty("source_path", track.sourcePath);
            json.addProperty("display_label", track.title);
            json.addProperty("duration", track.duration);
            addPrices(json, track.prices);
            JsonObject appearances = new JsonObject();
            track.appearances.forEach(
                    (kind, appearance) -> appearances.add(kind.id, appearanceToJson(kind.id, appearance)));
            json.add("legacy_appearances", appearances);
            array.add(json);
        }
        return array;
    }

    private static JsonObject appearanceToJson(String kind, Appearance appearance) {
        JsonObject json = new JsonObject();
        json.addProperty("kind", kind);
        json.addProperty("selected_asset_key", appearance.key);
        json.addProperty("source", appearance.custom ? "custom" : "default");
        json.addProperty("sprite_mode", appearance.dual ? "dual" : "single");
        json.addProperty("inventory_full", appearance.inventory);
        json.addProperty("world_full", appearance.world);
        json.addProperty("inventory_empty", appearance.inventoryEmpty);
        json.addProperty("world_empty", appearance.worldEmpty);
        return json;
    }

    private static void addPrices(JsonObject json, Map<MediaKind, Integer> prices) {
        JsonObject object = new JsonObject();
        prices.forEach((kind, price) -> {
            if (price != null) {
                object.addProperty(kind.id, price);
            }
        });
        if (object.size() > 0) {
            json.add("prices", object);
        }
    }

    // ---------------------------------------------------------------- reading

    static Project fromJson(JsonObject json) {
        Project project = new Project();
        project.modName = string(json, "mod_name", "");
        project.modId = string(json, "mod_id", "");
        project.parentModId = string(json, "parent_mod_id", Project.DEFAULT_PARENT_MOD_ID);
        project.shopModId = string(json, "shop_mod_id", Project.DEFAULT_SHOP_MOD_ID);
        project.author = string(json, "author", "");
        project.posterPath = string(json, "workshop_poster_path", "");
        project.writeNameOnPoster = bool(json, "write_mod_name_on_poster", true);
        project.workshopFolder = string(json, "workshop_output_folder", "");
        project.sampleRate = integer(json, "sample_rate", 44100);
        project.compression = Compression.nearest(number(json, "compression_quality", Compression.MEDIUM.level));
        project.reencodeOgg = bool(json, "reencode_existing_ogg", false);
        project.automaticTextures = bool(json, "automatic_textures_enabled", true);

        boolean oldSinglesProject = bool(json, "legacy_mode_enabled", false);
        forEachObject(json.get("media_rows"), entry -> project.rows.add(
                rowFromJson(entry, project.rows.size() + 1, oldSinglesProject)));
        if (project.rows.isEmpty()) {
            project.addRow();
        }

        JsonObject customImages = object(json, "custom_assets");
        for (AppearanceKind kind : AppearanceKind.values()) {
            List<CustomImage> images = project.customImages.get(kind);
            forEachObject(customImages.get(kind.id), entry -> images.add(customImageFromJson(entry, kind, images.size() + 1)));
        }
        forEachObject(json.get("generated_assets"), entry -> {
            GeneratedImage image = new GeneratedImage();
            image.kind = AppearanceKind.byId(string(entry, "kind", "").strip());
            if (image.kind == null) {
                return;
            }
            image.coverPath = string(entry, "cover_path", "");
            image.key = string(entry, "asset_key", "");
            image.label = string(entry, "label", "");
            image.inventory = string(entry, "inventory_full", "");
            image.world = string(entry, "world_full", "");
            image.sourceName = string(entry, "source_name", "");
            project.generatedImages.add(image);
        });
        return project;
    }

    private static MediaRow rowFromJson(JsonObject json, int position, boolean oldSinglesProject) {
        MediaRow row = new MediaRow(integer(json, "row_id", position));
        row.name = string(json, "media_name", "Media Row " + position);
        String mode = string(json, "row_mode", "");
        row.singles = mode.equals("singles") || (oldSinglesProject && !mode.equals("mixtape"));
        row.coverPath = string(json, "cover_path", "");

        JsonObject enabled = object(json, "enabled_media");
        JsonObject modes = object(json, "media_modes");
        JsonObject appearances = object(json, "appearances");
        for (MediaKind kind : MediaKind.values()) {
            row.enabled.put(kind, bool(enabled, kind.id, true));
            String splitMode = string(modes, kind.id, "");
            if (splitMode.equals("split") || splitMode.equals("single")) {
                row.split.put(kind, splitMode.equals("split"));
            }
        }
        for (AppearanceKind kind : AppearanceKind.values()) {
            readAppearance(object(appearances, kind.id), row.appearances.get(kind));
        }
        forEachObject(json.get("tracks_a"), entry -> row.sideA.add(trackFromJson(entry)));
        forEachObject(json.get("tracks_b"), entry -> row.sideB.add(trackFromJson(entry)));
        readPrices(json, row.prices, olderAlbumPrice(json, row));
        return row;
    }

    private static Track trackFromJson(JsonObject json) {
        Track track = new Track();
        track.sourcePath = string(json, "source_path", "");
        track.title = string(json, "display_label", "");
        track.duration = string(json, "duration", "");
        readPrices(json, track.prices, price(json, "price"));
        JsonObject appearances = object(json, "legacy_appearances");
        for (MediaKind kind : MediaKind.values()) {
            readAppearance(object(appearances, kind.id), track.appearances.get(kind));
        }
        return track;
    }

    private static void readAppearance(JsonObject json, Appearance appearance) {
        appearance.key = string(json, "selected_asset_key", "");
        appearance.custom = string(json, "source", "").equals("custom");
        appearance.dual = string(json, "sprite_mode", "").equals("dual");
        appearance.inventory = string(json, "inventory_full", "");
        appearance.world = string(json, "world_full", "");
        appearance.inventoryEmpty = string(json, "inventory_empty", "");
        appearance.worldEmpty = string(json, "world_empty", "");
    }

    private static CustomImage customImageFromJson(JsonObject json, AppearanceKind kind, int position) {
        CustomImage image = new CustomImage();
        image.inventory = string(json, "inventory_full", "");
        image.world = string(json, "world_full", "");
        image.inventoryEmpty = string(json, "inventory_empty", "");
        image.worldEmpty = string(json, "world_empty", "");
        image.dual = string(json, "sprite_mode", "").equals("dual");
        image.key = string(json, "key", "").strip();
        if (image.key.isEmpty()) {
            image.key = "custom:" + kind.id + ":" + position;
        }
        image.label = string(json, "label", "").strip();
        if (image.label.isEmpty()) {
            image.label = Names.stem(image.inventory);
        }
        if (image.label.isEmpty()) {
            image.label = "Custom " + position;
        }
        return image;
    }

    // ---------------------------------------------------------------- tolerant accessors

    static void forEachObject(JsonElement element, Consumer<JsonObject> action) {
        if (element != null && element.isJsonArray()) {
            for (JsonElement entry : element.getAsJsonArray()) {
                if (entry.isJsonObject()) {
                    action.accept(entry.getAsJsonObject());
                }
            }
        }
    }

    static JsonObject object(JsonObject json, String name) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }

    static String string(JsonObject json, String name, String fallback) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
    }

    static boolean bool(JsonObject json, String name, boolean fallback) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                ? value.getAsBoolean()
                : fallback;
    }

    static double number(JsonObject json, String name, double fallback) {
        JsonElement value = json.get(name);
        try {
            return value != null && value.isJsonPrimitive() ? value.getAsDouble() : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int integer(JsonObject json, String name, int fallback) {
        double value = number(json, name, fallback);
        return value >= 1 && value <= Integer.MAX_VALUE ? (int) value : fallback;
    }

    /** @param older the price for all media in files that do not have one for each */
    private static void readPrices(JsonObject json, Map<MediaKind, Integer> prices, Integer older) {
        JsonObject object = object(json, "prices");
        for (MediaKind kind : MediaKind.values()) {
            Integer price = json.has("prices") ? price(object, kind.id) : older;
            if (price != null) {
                prices.put(kind, price);
            }
        }
    }

    /** Older files have one price for the album, or one for each side and one for items with both sides. */
    private static Integer olderAlbumPrice(JsonObject json, MediaRow row) {
        if (json.has("price")) {
            return price(json, "price");
        }
        Integer a = price(json, "price_a");
        Integer b = price(json, "price_b");
        if (row.sideB.isEmpty()) {
            return a;
        }
        if (row.sideA.isEmpty()) {
            return b;
        }
        Integer full = price(json, "price_full");
        return full != null ? full : a != null ? a : b;
    }

    private static Integer price(JsonObject json, String name) {
        int value = integer(json, name, 0);
        return value > 0 ? value : null;
    }
}
