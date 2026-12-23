package newmusicbuilder.export;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import newmusicbuilder.assets.Picture;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Side;
import newmusicbuilder.model.Track;

/** Everything that will be exported, with its final IDs and file names. */
public final class ExportPlan {
    private static final Pattern DEFAULT_ROW_NAME = Pattern.compile("Media Mix (\\d+)");

    public final Project project;
    public final String moduleId;
    /** Every mixtape row is one album; every song of a singles row is an album of its own. */
    public final List<Album> albums = new ArrayList<>();
    /** Source files and their files in the pack. */
    private final Map<Object, String> filesBySource = new HashMap<>();

    private ExportPlan(Project project) {
        this.project = project;
        this.moduleId = Names.moduleId(project.modId);
    }

    /**
     * @param number position in the album, counting through both sides
     * @param sound ID of the sound; single songs have one sound per item instead, named like the item
     * @param file path of the audio file inside {@code media/sound/<module>}, the same for all songs that are made
     *     from the same source file
     * @param labelKey translation key of the title
     */
    public record Song(Track track, String title, int number, String sound, String file, String labelKey) {}

    public record AlbumSide(Side side, List<Song> songs) {}

    /**
     * An item that plays music.
     *
     * @param side the side it plays, or null when it plays everything
     * @param price shop price, or null when it is not sold
     */
    public record Item(String id, String displayName, MediaKind media, Side side, Integer price) {}

    public static final class Album {
        public final MediaRow row;
        public final String id;
        public final String title;
        /** Lua file that registers the album. */
        String luaFile;
        public final List<AlbumSide> sides = new ArrayList<>();
        final Map<AppearanceKind, Picture> pictures = new EnumMap<>(AppearanceKind.class);

        private Album(MediaRow row, String id, String title) {
            this.row = row;
            this.id = id;
            this.title = title;
        }

        public boolean isSingle() {
            return row.singles;
        }

        public List<Song> songs() {
            return sides.stream().flatMap(side -> side.songs().stream()).toList();
        }

        List<MediaKind> media() {
            List<MediaKind> media = new ArrayList<>();
            for (MediaKind kind : MediaKind.values()) {
                if (row.isEnabled(kind)) {
                    media.add(kind);
                }
            }
            return media;
        }

        /** The items of a medium: one for the whole album, or one per side to flip between. */
        List<Item> items(MediaKind media) {
            String prefix = id + media.label;
            if (isSingle()) {
                return List.of(new Item(
                        prefix, title + " (" + media.label + ")", media, null,
                        songs().get(0).track().prices.get(media)));
            }
            if (!row.exportsSplit(media)) {
                return List.of(new Item(prefix, title + " (" + media.label + ")", media, null,
                        row.prices.get(media)));
            }
            List<Item> items = new ArrayList<>();
            for (Side side : Side.values()) {
                // Whoever buys the A side has the B side, too.
                items.add(new Item(prefix + side, title + " (" + media.label + " " + side + "-side)", media, side,
                        side == Side.A ? row.prices.get(media) : null));
            }
            return items;
        }

        /** Containers exist for albums only. */
        String containerId(MediaKind media, boolean full) {
            String suffix = switch (media) {
                case CASSETTE -> "CassetteCase";
                case VINYL -> "Jacket";
                case CD -> "CDCover";
            };
            return id + suffix + (full ? "Full" : "Empty");
        }

        String containerName(MediaKind media, boolean full) {
            String label = switch (media) {
                case CASSETTE -> "Cassette Case";
                case VINYL -> "Jacket";
                case CD -> "CD Cover";
            };
            return title + " " + label + (full ? " (Full)" : " (Empty)");
        }
    }

    /** The songs without repetitions: one for each audio file in the pack. */
    public Collection<Song> distinctSongs() {
        Map<String, Song> songs = new LinkedHashMap<>();
        for (Album album : albums) {
            album.songs().forEach(song -> songs.putIfAbsent(song.file(), song));
        }
        return songs.values();
    }

    /** All items that have a price. */
    public List<Item> soldItems() {
        List<Item> sold = new ArrayList<>();
        for (Album album : albums) {
            for (MediaKind media : album.media()) {
                album.items(media).stream().filter(item -> item.price() != null).forEach(sold::add);
            }
        }
        return sold;
    }

    // ---------------------------------------------------------------- planning

    public static ExportPlan create(Project project, PictureCatalog catalog) {
        ExportPlan plan = new ExportPlan(project);
        Set<String> albumIds = new HashSet<>();
        Set<String> songIds = new HashSet<>();
        Set<String> singleFiles = new HashSet<>();
        for (MediaRow row : project.rows) {
            if (row.singles) {
                plan.addSingles(row, catalog, albumIds, singleFiles);
            } else {
                plan.addAlbum(row, catalog, albumIds, songIds);
            }
        }
        plan.nameSinglesFiles();
        return plan;
    }

    private void addAlbum(MediaRow row, PictureCatalog catalog, Set<String> albumIds, Set<String> songIds) {
        if (row.sideA.isEmpty() && row.sideB.isEmpty()) {
            return;
        }
        Album album = new Album(row, Names.uniqueId(row.name, albumIds, "MediaRow" + row.id), row.name);
        album.luaFile = moduleId + "_Album_" + album.id;
        int number = 0;
        for (Side side : Side.values()) {
            List<Track> tracks = side == Side.A ? row.sideA : row.sideB;
            if (tracks.isEmpty()) {
                continue;
            }
            List<Song> songs = new ArrayList<>();
            String sideId = album.id + "Side" + side;
            for (int i = 1; i <= tracks.size(); i++) {
                Track track = tracks.get(i - 1);
                String title = title(track, "Track");
                String fileId = Names.uniqueId(sideId + "_" + i + "_" + title, songIds, sideId + "Track" + i);
                songs.add(song(album, track, title, ++number, album.id + "/" + side + "-Side/" + fileId + ".ogg"));
            }
            album.sides.add(new AlbumSide(side, songs));
        }
        for (AppearanceKind kind : AppearanceKind.values()) {
            album.pictures.put(kind, catalog.resolve(project, kind, row.appearances.get(kind)));
        }
        albums.add(album);
    }

    private void addSingles(MediaRow row, PictureCatalog catalog, Set<String> albumIds, Set<String> singleFiles) {
        for (int i = 1; i <= row.sideA.size(); i++) {
            Track track = row.sideA.get(i - 1);
            String title = title(track, "Track " + i);
            Album album = new Album(row, Names.uniqueSingleId(title, albumIds, "LegacyTrack" + i), title);
            String fileName = Names.soundFileComponent(title);
            boolean usable = !fileName.isEmpty() && fileName.chars().allMatch(c -> c < 128);
            String file = Names.withCounter(usable ? fileName : album.id, singleFiles) + ".ogg";
            album.sides.add(new AlbumSide(Side.A, List.of(song(album, track, title, 1, file))));
            for (MediaKind kind : MediaKind.values()) {
                album.pictures.put(kind.playable(),
                        catalog.resolve(project, kind.playable(), track.appearances.get(kind)));
            }
            albums.add(album);
        }
    }

    private Song song(Album album, Track track, String title, int number, String file) {
        String suffix = String.format(Locale.ROOT, "%02d", number);
        String sharedFile = filesBySource.computeIfAbsent(sourceKey(track, file), key -> file);
        return new Song(track, title, number, moduleId + album.id + suffix, sharedFile,
                "UI_" + moduleId + "_" + album.id + "_Song_" + suffix);
    }

    /** Equal for songs that are made from the same file. */
    private static Object sourceKey(Track track, String file) {
        if (track.sourcePath.isBlank()) {
            return file;
        }
        try {
            return Path.of(track.sourcePath).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            return track.sourcePath;
        }
    }

    private static String title(Track track, String fallback) {
        String title = track.title.isEmpty() ? Names.stem(track.sourcePath) : track.title;
        return title.isEmpty() ? fallback : title;
    }

    /** All songs of a singles row share one Lua file, which is named after the row. */
    private void nameSinglesFiles() {
        Set<String> albumFiles = new HashSet<>();
        for (Album album : albums) {
            if (!album.isSingle()) {
                albumFiles.add(album.luaFile.toLowerCase(Locale.ROOT));
            }
        }
        for (Album album : albums) {
            if (album.isSingle()) {
                String name = album.row.name.isBlank() ? album.title : album.row.name.strip();
                Matcher unnamed = DEFAULT_ROW_NAME.matcher(name);
                String id = unnamed.matches()
                        ? "SinglesGroup" + unnamed.group(1)
                        : Names.exportId(name, "SinglesGroup" + album.row.id);
                album.luaFile = moduleId + "_Album_" + id;
                while (albumFiles.contains(album.luaFile.toLowerCase(Locale.ROOT))) {
                    album.luaFile += "_Singles";
                }
            }
        }
    }
}
