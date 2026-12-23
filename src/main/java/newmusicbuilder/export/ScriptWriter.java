package newmusicbuilder.export;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import newmusicbuilder.export.ExportPlan.Album;
import newmusicbuilder.export.ExportPlan.Item;
import newmusicbuilder.export.ExportPlan.Song;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.MediaKind;

/** Writes the item, model and sound scripts. */
final class ScriptWriter {
    private final ExportPlan plan;
    private final Textures textures;
    private final Text items = new Text();
    /** Model name to its script. Items that look the same share a model. */
    private final Map<String, String> models = new LinkedHashMap<>();

    ScriptWriter(ExportPlan plan, Textures textures) {
        this.plan = plan;
        this.textures = textures;
        for (Album album : plan.albums) {
            for (MediaKind media : album.media()) {
                String weight = media == MediaKind.CASSETTE ? "0.02" : "0.03";
                for (Item item : album.items(media)) {
                    addItem(album, media.playable(), false, item.id(), item.displayName(), weight);
                }
            }
            if (album.isSingle()) {
                continue;
            }
            for (MediaKind media : album.media()) {
                String weight = media == MediaKind.VINYL ? "0.12" : "0.10";
                for (boolean full : new boolean[] {false, true}) {
                    addItem(album, media.container(), !full, album.containerId(media, full),
                            album.containerName(media, full), weight);
                }
            }
        }
    }

    private Text header() {
        return new Text()
                .line("module %s", plan.moduleId)
                .line("{")
                .line("    imports")
                .line("    {")
                .line("        Base")
                .line("    }")
                .line("");
    }

    String items() {
        return header()
                .append(items)
                .line("}")
                .toString();
    }

    String models() {
        Text text = header();
        models.values().forEach(text::append);
        return text.line("}").toString();
    }

    String sounds() {
        Text text = new Text().line("module %s", plan.moduleId).line("{");
        for (Album album : plan.albums) {
            if (album.isSingle()) {
                // The mod looks up the sound of a single song by the ID of the item.
                for (MediaKind media : album.media()) {
                    addSound(text, album.items(media).get(0).id(), album.songs().get(0));
                }
            } else {
                album.songs().forEach(song -> addSound(text, song.sound(), song));
            }
        }
        return text.line("}").toString();
    }

    private void addItem(
            Album album, AppearanceKind kind, boolean empty, String id, String displayName, String weight) {
        String texture = textures.model(album, kind, empty);
        String model = modelName(kind, texture);
        models.putIfAbsent(model, modelScript(model, kind, texture));
        items.line("    item %s", id)
                .line("    {")
                .line("        ItemType = base:normal,")
                .line("        DisplayCategory = Entertainment,")
                .line("        Weight = %s,", weight)
                .line("        Icon = %s,", textures.icon(album, kind, empty))
                // A comma would end the value.
                .line("        DisplayName = %s,", Names.collapseWhitespace(displayName.replace(",", " - ")).strip())
                .line("        WorldStaticModel = %s.%s,", plan.moduleId, model)
                .line("        CanSpawn = true,")
                .line("    }")
                .line("");
    }

    private void addSound(Text text, String id, Song song) {
        text.line("    sound %s", id)
                .line("    {")
                .line("        category = Music,")
                .line("        master = Music,")
                .line("        clip { file = media/sound/%s/%s, distanceMax = 30, }", plan.moduleId, song.file())
                .line("    }");
    }

    private static String modelName(AppearanceKind kind, String texture) {
        String prefix = switch (kind) {
            case CASSETTE -> "Cassette";
            case VINYL -> "Vinyl";
            case CD -> "CD";
            case CASE -> "CassetteCase";
            case JACKET -> "Jacket";
            case CD_COVER -> "CDCover";
        };
        String readable = Names.exportId(texture, prefix);
        readable = readable.substring(0, Math.min(24, readable.length()));
        String digest = Names.sha1(kind.id + ":" + texture).toUpperCase(Locale.ROOT).substring(0, 8);
        return "Shared" + prefix + readable + digest;
    }

    private static String modelScript(String name, AppearanceKind kind, String texture) {
        String mesh = switch (kind) {
            case CASSETTE -> "NM_Cassette";
            case VINYL -> "NM_Vinyl";
            case CD -> "NM_CD";
            case CASE -> "NM_CassetteCase";
            case JACKET -> "NM_Jacket";
            case CD_COVER -> "NM_CDCover";
        };
        String scale = switch (kind) {
            case CASSETTE, CASE -> "0.0005";
            case VINYL -> "0.12";
            case CD -> "0.4";
            case JACKET -> "0.1";
            case CD_COVER -> "0.06";
        };
        Text text = new Text()
                .line("    model %s", name)
                .line("    {")
                .line("        mesh = WorldItems/%s,", mesh)
                .line("        texture = %s/%s,", Textures.folder(kind), texture)
                .line("        scale = %s,", scale);
        if (kind == AppearanceKind.CASSETTE) {
            addAttachment(text, "0.0 0.10 0.0", "180.0 0.0 0.0");
        } else if (kind == AppearanceKind.CASE) {
            addAttachment(text, "0.0 0.0 0.0", "0.0 0.0 0.0");
        }
        return text.line("    }").line("").toString();
    }

    private static void addAttachment(Text text, String offset, String rotate) {
        text.line("        attachment world")
                .line("        {")
                .line("            offset = %s,", offset)
                .line("            rotate = %s,", rotate)
                .line("        }");
    }
}
