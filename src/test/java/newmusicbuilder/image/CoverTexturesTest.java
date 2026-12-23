package newmusicbuilder.image;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.model.Appearance;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.GeneratedImage;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Track;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CoverTexturesTest {
    @TempDir
    Path temp;

    private static void loseTexture(Appearance appearance) {
        appearance.key = "generated:x";
        appearance.custom = true;
        appearance.inventory = "gone.png";
        appearance.world = "gone.png";
    }

    @Test
    void restoresLostTexturesAndKeepsOtherChoices() throws IOException {
        Path cover = temp.resolve("cover.png");
        ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", cover.toFile());
        Project project = Project.createDefault();
        MediaRow row = project.rows.get(0);
        row.coverPath = cover.toString();
        Track song = new Track();
        row.sideA.add(song);
        loseTexture(row.appearances.get(AppearanceKind.CASSETTE));
        loseTexture(song.appearances.get(MediaKind.VINYL));
        row.appearances.get(AppearanceKind.VINYL).key = "vinyl:2";

        Map<AppearanceKind, List<Appearance>> lost = CoverTextures.lost(row);
        assertEquals(Set.of(AppearanceKind.CASSETTE, AppearanceKind.VINYL), lost.keySet());
        PictureCatalog catalog = new PictureCatalog();
        List<GeneratedImage> images = CoverTextures.render(row.coverPath, List.copyOf(lost.keySet()),
                CoverTextures.shell(catalog, project, row, AppearanceKind.CASSETTE),
                CoverTextures.shell(catalog, project, row, AppearanceKind.CASE), temp.resolve("textures"));
        CoverTextures.restore(project, lost, images);

        assertTrue(Files.isRegularFile(Path.of(row.appearances.get(AppearanceKind.CASSETTE).inventory)));
        assertTrue(Files.isRegularFile(Path.of(song.appearances.get(MediaKind.VINYL).world)));
        assertEquals("vinyl:2", row.appearances.get(AppearanceKind.VINYL).key);
        assertTrue(CoverTextures.lost(row).isEmpty());
    }
}
