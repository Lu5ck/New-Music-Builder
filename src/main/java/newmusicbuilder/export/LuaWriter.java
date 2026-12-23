package newmusicbuilder.export;

import static newmusicbuilder.export.Text.quote;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import newmusicbuilder.export.ExportPlan.Album;
import newmusicbuilder.export.ExportPlan.AlbumSide;
import newmusicbuilder.export.ExportPlan.Item;
import newmusicbuilder.export.ExportPlan.Song;
import newmusicbuilder.model.MediaKind;

/** Writes the Lua files that register the albums and songs with the New Music mod. */
final class LuaWriter {
    private static final String SINGLES_HEADER = """
            pcall(require, "TCMusicDefenitions")
            pcall(require, "shared/contracts/NMCoverViewResolver")
            local CASSETTE_CARRIER = "tsarcraft_music_01_62"
            local VINYL_CARRIER = "tsarcraft_music_01_63"
            local CD_CARRIER = "tsarcraft_music_01_64"

            GlobalMusic = GlobalMusic or {}

            local function norm(value)
                local text = tostring(value or "")
                if text == "" then
                    return ""
                end
                return text
            end

            local function shortType(itemType)
                local name = norm(itemType)
                local dotPos = string.find(name, ".", 1, true)
                if dotPos then
                    return string.sub(name, dotPos + 1)
                end
                return name
            end

            local function registerCarrier(itemType, carrier)
                local key = shortType(itemType)
                if key == "" or carrier == "" then
                    return
                end
                GlobalMusic[key] = carrier
            end

            local function registerCover(mediaFullType, texture)
                if mediaFullType == "" or texture == "" then
                    return
                end
                if NMCoverViewResolver and NMCoverViewResolver.registerLinkedCover then
                    NMCoverViewResolver.registerLinkedCover(mediaFullType, texture)
                end
            end

            -- Singles runtime:
            -- Direct legacy-flat registrations for fast load.

            """;

    private final ExportPlan plan;
    private final Textures textures;

    LuaWriter(ExportPlan plan, Textures textures) {
        this.plan = plan;
        this.textures = textures;
    }

    /** File names without extension, and their content. */
    Map<String, String> files() {
        Map<String, Text> files = new LinkedHashMap<>();
        for (Album album : plan.albums) {
            if (album.isSingle()) {
                Text file = files.computeIfAbsent(album.luaFile, name -> new Text().append(SINGLES_HEADER));
                addSingle(file, album);
            } else {
                files.put(album.luaFile, album(album));
            }
        }
        Map<String, String> result = new LinkedHashMap<>();
        result.put(plan.moduleId + "_PackBootstrap", bootstrap(new LinkedHashSet<>(files.keySet())));
        files.forEach((name, text) -> result.put(name, text.toString()));
        return result;
    }

    private String bootstrap(Iterable<String> files) {
        List<Album> albums = plan.albums.stream().filter(album -> !album.isSingle()).toList();
        Text text = new Text().line("pcall(require, \"shared/contracts/NMMediaContract\")");
        if (!albums.isEmpty()) {
            text.line("require \"NMAlbumPackBuilder\"");
        }
        files.forEach(file -> text.line("require \"%s\"", file));
        text.line("")
                .line("-- Pack bootstrap:")
                .line("-- Mixtapes stay on NMAlbumPackBuilder; Singles self-register on require.")
                .line("local PACK_MODULE = \"%s\"", plan.moduleId);
        if (!albums.isEmpty()) {
            text.line("")
                    .line("NMAlbumPackBuilder.registerAlbumPack({")
                    .line("    module = PACK_MODULE,")
                    .line("    albums = {");
            albums.forEach(album -> text.line("        %s,", tableName(album)));
            text.line("    },").line("})");
        }
        return text.toString();
    }

    private String tableName(Album album) {
        return "NM" + plan.moduleId + "Album_" + album.id;
    }

    private Text album(Album album) {
        Text text = new Text()
                .line("-- Album guide:")
                .line("-- Edit the track list and keep it in numbered order.")
                .line("-- Media entries may be full or split depending on each builder row toggle.")
                .line("")
                .line("%s = {", tableName(album))
                .line("    id = %s,", quote(album.id))
                .line("    title = %s,", quote(album.title))
                .line("    trackSource = {")
                .line("        soundPrefix = %s,", quote(plan.moduleId + album.id))
                .line("        explicit = {");
        for (AlbumSide side : album.sides) {
            addSongs(text, side.side().name().toLowerCase(Locale.ROOT), side.songs());
        }
        addSongs(text, "full", album.songs());
        text.line("        },").line("        labels = {");
        album.songs().forEach(song -> text.line("            %s,", quote(song.labelKey())));
        text.line("        },").line("    },").line("    media = {");
        album.media().forEach(media -> addMedium(text, album, media));
        text.line("    },").line("    coverGroups = {");
        if (!album.media().isEmpty()) {
            String media = album.media().stream().map(kind -> quote(kind.id)).collect(Collectors.joining(", "));
            text.line("        {")
                    .line("            mode = \"linked\",")
                    .line("            texture = %s,", quote(textures.cover(album)))
                    .line("            includePlayable = { %s },", media)
                    .line("            includeContainers = { %s },", media)
                    .line("            includeEmptyContainers = { %s },", media)
                    .line("        },");
        }
        return text.line("    },").line("}");
    }

    private static void addSongs(Text text, String key, List<Song> songs) {
        text.line("            %s = {", key);
        for (Song song : songs) {
            text.line("                { label = %s, sound = %s, trackNumber = %d },",
                    quote(song.labelKey()), quote(song.sound()), song.number());
        }
        text.line("            },");
    }

    private static void addMedium(Text text, Album album, MediaKind media) {
        List<Item> items = album.items(media);
        boolean split = items.size() > 1;
        text.line("        %s = {", media.id)
                .line("            mode = \"%s\",", split ? "split" : "full")
                .line("            items = {");
        for (Item item : items) {
            String key = split ? item.side().name().toLowerCase(Locale.ROOT) : "full";
            text.line("                %s = %s,", key, quote(item.id()));
        }
        text.line("                containerEmpty = %s,", quote(album.containerId(media, false)))
                .line("                containerFull = %s,", quote(album.containerId(media, true)))
                .line("            },");
        if (split) {
            text.line("            ranges = {");
            for (AlbumSide side : album.sides) {
                List<Song> songs = side.songs();
                text.line("                %s = { %d, %d },", side.side().name().toLowerCase(Locale.ROOT),
                        songs.get(0).number(), songs.get(songs.size() - 1).number());
            }
            text.line("            },");
        }
        text.line("        },");
    }

    private void addSingle(Text text, Album album) {
        for (MediaKind media : album.media()) {
            String item = album.items(media).get(0).id();
            text.line("registerCarrier(%s, %s_CARRIER)", quote(item), media.name())
                    .line("registerCover(%s, %s)", quote(plan.moduleId + "." + item), quote(textures.cover(album)))
                    .line("");
        }
    }

    /** Translation keys of the song titles. */
    Map<String, String> labels() {
        Map<String, String> labels = new LinkedHashMap<>();
        List<Album> ordered = new ArrayList<>(plan.albums);
        ordered.sort((a, b) -> Boolean.compare(a.isSingle(), b.isSingle()));
        for (Album album : ordered) {
            if (!album.media().isEmpty()) {
                album.songs().forEach(song -> labels.put(song.labelKey(), song.title()));
            }
        }
        return labels;
    }
}
