package newmusicbuilder.project;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.model.Appearance;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Track;

/** Finds out which files of a project have been moved or deleted since it was saved. */
public final class MissingFiles {
    private MissingFiles() {}

    public static Set<String> of(Project project) {
        Set<String> missing = new LinkedHashSet<>();
        addIfMissing(missing, project.posterPath);
        for (MediaRow row : project.rows) {
            addIfMissing(missing, row.coverPath);
            List<Appearance> pictures = new ArrayList<>(row.appearances.values());
            for (List<Track> side : List.of(row.sideA, row.sideB)) {
                for (Track track : side) {
                    addIfMissing(missing, track.sourcePath);
                    pictures.addAll(track.appearances.values());
                }
            }
            for (Appearance picture : pictures) {
                // Pictures made from the cover can be made again.
                if (picture.custom && !picture.key.startsWith("generated:")) {
                    addIfMissing(missing, picture.inventory);
                    addIfMissing(missing, picture.world);
                    addIfMissing(missing, picture.inventoryEmpty);
                    addIfMissing(missing, picture.worldEmpty);
                }
            }
        }
        return missing;
    }

    private static void addIfMissing(Set<String> missing, String path) {
        if (!path.isBlank() && !Assets.isFile(path.strip())) {
            missing.add(path);
        }
    }
}
