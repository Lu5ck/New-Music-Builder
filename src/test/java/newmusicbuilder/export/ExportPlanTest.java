package newmusicbuilder.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Track;
import org.junit.jupiter.api.Test;

class ExportPlanTest {
    private final Project project = new Project();

    private MediaRow row(String name) {
        MediaRow row = project.addRow();
        row.name = name;
        return row;
    }

    private static Track track(String title) {
        Track track = new Track();
        track.sourcePath = title + ".mp3";
        track.title = title;
        return track;
    }

    private Map<String, Integer> sold() {
        Map<String, Integer> prices = new TreeMap<>();
        plan().soldItems().forEach(item -> prices.put(item.id(), item.price()));
        return prices;
    }

    private ExportPlan plan() {
        project.modId = "Pack";
        return ExportPlan.create(project, new PictureCatalog());
    }

    @Test
    void separateSidesAndFullItemsHaveTheirOwnPrices() {
        MediaRow row = row("Album");
        row.sideA.add(track("one"));
        row.sideB.add(track("two"));
        row.split.put(MediaKind.CASSETTE, true);
        row.split.put(MediaKind.VINYL, false);
        row.enabled.put(MediaKind.CD, false);
        row.priceA = 10;
        row.priceB = 20;
        row.priceFull = 25;
        assertEquals(Map.of("AlbumCassetteA", 10, "AlbumCassetteB", 20, "AlbumVinyl", 25), sold());

        row.priceB = null;
        assertEquals(Map.of("AlbumCassetteA", 10, "AlbumVinyl", 25), sold());
    }

    @Test
    void albumsWithOneSideUseThePriceOfThatSide() {
        MediaRow row = row("Album");
        row.sideB.add(track("two"));
        row.priceA = 10;
        row.priceB = 20;
        row.priceFull = 25;
        assertEquals(Map.of("AlbumCassette", 20, "AlbumVinyl", 20, "AlbumCD", 20), sold());
    }

    @Test
    void everySingleHasItsOwnPrice() {
        MediaRow row = row("Singles");
        row.singles = true;
        row.enabled.put(MediaKind.VINYL, false);
        row.enabled.put(MediaKind.CD, false);
        row.priceA = 99;
        row.sideA.addAll(List.of(track("one"), track("two"), track("three")));
        row.sideA.get(0).price = 5;
        row.sideA.get(2).price = 7;
        assertEquals(Map.of("oneCassette", 5, "threeCassette", 7), sold());
    }

    @Test
    void rowsWithTheSameNamesDoNotOverwriteEachOther() {
        for (boolean singles : new boolean[] {false, true, false, true}) {
            MediaRow row = row("Same");
            row.singles = singles;
            row.sideA.add(track("Same"));
            row.sideA.get(0).sourcePath = row.id + ".mp3";
        }
        List<ExportPlan.Album> albums = plan().albums;
        assertEquals(4, albums.stream().map(album -> album.id.toLowerCase(Locale.ROOT)).distinct().count());
        assertEquals(4, albums.stream().map(album -> album.songs().get(0).file()).distinct().count());
        assertNotEquals(albums.get(0).luaFile, albums.get(1).luaFile);
    }

    @Test
    void songsFromTheSameFileShareTheFirstOnesFile() {
        MediaRow singles = row("Singles");
        singles.singles = true;
        singles.sideA.add(track("One"));
        MediaRow album = row("Album");
        album.sideA.addAll(List.of(track("One"), track("Two")));
        album.sideB.add(track("Two"));
        // Songs without a file have nothing in common.
        for (String title : List.of("Three", "Four")) {
            album.sideB.add(track(title));
            album.sideB.get(album.sideB.size() - 1).sourcePath = "";
        }
        List<ExportPlan.Album> albums = plan().albums;
        assertEquals("One.ogg", albums.get(0).songs().get(0).file());
        List<String> files = albums.get(1).songs().stream().map(ExportPlan.Song::file).toList();
        assertEquals(List.of("One.ogg", "Album/A-Side/AlbumSideA2Two.ogg", "Album/A-Side/AlbumSideA2Two.ogg",
                "Album/B-Side/AlbumSideB2Three.ogg", "Album/B-Side/AlbumSideB3Four.ogg"), files);
        assertEquals(4, plan().distinctSongs().size());
    }

    @Test
    void emptyRowsAreLeftOut() {
        row("Empty");
        assertEquals(List.of(), plan().albums);
    }
}
