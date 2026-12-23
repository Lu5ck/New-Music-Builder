package newmusicbuilder.project;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import newmusicbuilder.assets.Picture;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.model.Appearance;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Track;

/** Switches a row between one album with two sides and a list of single songs. */
public final class RowModes {
    private RowModes() {}

    /** Puts all songs on one list and gives each of them random pictures. */
    public static void toSingles(Project project, MediaRow row, PictureCatalog catalog) {
        row.singles = true;
        row.sideA.addAll(row.sideB);
        row.sideB.clear();
        row.sideA.forEach(track -> chooseRandomPictures(project, track, catalog));
    }

    /** Puts all songs on the A side. The album gets the pictures of the first song. */
    public static void toMixtape(MediaRow row) {
        row.singles = false;
        if (row.sideA.isEmpty()) {
            return;
        }
        for (MediaKind kind : MediaKind.values()) {
            Appearance picture = row.sideA.get(0).appearances.get(kind);
            if (!picture.key.isEmpty()) {
                row.appearances.get(kind.playable()).set(picture);
            }
        }
    }

    public static void chooseRandomPictures(Project project, Track track, PictureCatalog catalog) {
        for (MediaKind kind : MediaKind.values()) {
            List<Picture> pictures = catalog.available(project, kind.playable());
            pictures.get(ThreadLocalRandom.current().nextInt(pictures.size())).applyTo(track.appearances.get(kind));
        }
    }
}
