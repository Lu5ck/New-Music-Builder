package newmusicbuilder.image;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.assets.Picture;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.export.Names;
import newmusicbuilder.image.Raster.Filter;
import newmusicbuilder.image.Raster.Mask;
import newmusicbuilder.model.Appearance;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.GeneratedImage;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Track;

/** Renders the inventory icons and world textures of a row from its cover image. */
public final class CoverTextures {
    /** Mask pixels count as covered above this alpha. */
    private static final int COVERED_ALPHA = 8;

    private final Raster cover;
    private final int[] averageColor;

    private CoverTextures(String coverPath) throws IOException {
        cover = Images.load(coverPath);
        averageColor = cover.averageColor();
    }

    /** The form in which cover paths are stored and compared. */
    public static String normalizePath(String path) {
        if (path.isBlank()) {
            return "";
        }
        try {
            return Path.of(path).toAbsolutePath().normalize().toString();
        } catch (InvalidPathException e) {
            return path;
        }
    }

    public static List<AppearanceKind> kindsFor(MediaRow row) {
        List<AppearanceKind> kinds = new ArrayList<>();
        for (AppearanceKind kind : AppearanceKind.values()) {
            // The bare CD has only one look.
            if (kind != AppearanceKind.CD && row.isEnabled(kind.media) && !(row.singles && kind.isContainer())) {
                kinds.add(kind);
            }
        }
        return kinds;
    }

    /**
     * Renders the pictures for all enabled media of a row. Nothing is added to the project yet, so
     * this can run in the background; see {@link #apply}.
     *
     * @param shells the pictures whose plastic parts are used for the cassette and its case
     */
    public static List<GeneratedImage> render(
            String coverPath, List<AppearanceKind> kinds, Picture cassetteShell, Picture caseShell, Path outputFolder)
            throws IOException {
        String path = normalizePath(coverPath);
        CoverTextures textures = new CoverTextures(path);
        String coverId = Names.sha1(path).substring(0, 16);
        List<GeneratedImage> images = new ArrayList<>();
        for (AppearanceKind kind : kinds) {
            Raster inventory;
            Raster world;
            switch (kind) {
                case CASSETTE -> {
                    inventory = textures.cassetteInventory(cassetteShell);
                    world = textures.cassetteWorld(cassetteShell);
                }
                case CASE -> {
                    inventory = textures.caseInventory(caseShell);
                    world = textures.caseWorld(caseShell);
                }
                case VINYL -> {
                    inventory = textures.vinylInventory();
                    world = textures.vinylWorld();
                }
                case JACKET -> {
                    inventory = textures.jacketInventory();
                    world = textures.jacketWorld();
                }
                case CD_COVER -> {
                    inventory = textures.cdCoverInventory();
                    world = textures.cdCoverWorld();
                }
                default -> throw new IllegalArgumentException("Cannot render " + kind);
            }
            Path folder = outputFolder.resolve(coverId);
            Path inventoryFile = folder.resolve(kind.id + "_inventory.png");
            Path worldFile = folder.resolve(kind.id + "_world.png");
            Images.save(inventory, inventoryFile);
            Images.save(world, worldFile);

            GeneratedImage image = new GeneratedImage();
            image.kind = kind;
            image.coverPath = path;
            image.key = "generated:" + kind.id + ":" + coverId;
            image.label = Names.stem(path) + " Generated";
            image.inventory = inventoryFile.toString();
            image.world = worldFile.toString();
            image.sourceName = Names.fileName(path);
            images.add(image);
        }
        return images;
    }

    /**
     * Adds rendered pictures to the project and selects them for the row. In singles mode the songs
     * keep their own pictures, and the new ones can be chosen for them.
     */
    public static void apply(Project project, MediaRow row, List<GeneratedImage> images) {
        for (GeneratedImage image : images) {
            add(project, image);
            if (!row.singles) {
                select(image, row.appearances.get(image.kind));
            }
        }
    }

    /** The choices of a row and its songs that stand for a rendered picture whose files are gone. */
    public static Map<AppearanceKind, List<Appearance>> lost(MediaRow row) {
        Map<AppearanceKind, List<Appearance>> lost = new EnumMap<>(AppearanceKind.class);
        row.appearances.forEach((kind, appearance) -> addIfLost(lost, kind, appearance));
        for (List<Track> side : List.of(row.sideA, row.sideB)) {
            for (Track track : side) {
                track.appearances.forEach((kind, appearance) -> addIfLost(lost, kind.playable(), appearance));
            }
        }
        return lost;
    }

    private static void addIfLost(
            Map<AppearanceKind, List<Appearance>> lost, AppearanceKind kind, Appearance appearance) {
        if (appearance.key.startsWith("generated:")
                && !(Assets.isFile(appearance.inventory) && Assets.isFile(appearance.world))) {
            lost.computeIfAbsent(kind, key -> new ArrayList<>()).add(appearance);
        }
    }

    /** Adds rendered pictures to the project and selects them only where they were selected before. */
    public static void restore(
            Project project, Map<AppearanceKind, List<Appearance>> lost, List<GeneratedImage> images) {
        for (GeneratedImage image : images) {
            add(project, image);
            lost.getOrDefault(image.kind, List.of()).forEach(appearance -> select(image, appearance));
        }
    }

    private static void add(Project project, GeneratedImage image) {
        project.generatedImages.removeIf(old -> old.kind == image.kind && old.coverPath.equals(image.coverPath));
        project.generatedImages.add(image);
    }

    private static void select(GeneratedImage image, Appearance appearance) {
        new Picture(image.key, image.label, image.kind, Picture.Origin.GENERATED, image.inventory, image.world, "", "")
                .applyTo(appearance);
    }

    /** The picture whose shell surrounds the cover. A picture made from a cover is no good as a shell. */
    public static Picture shell(PictureCatalog catalog, Project project, MediaRow row, AppearanceKind kind) {
        Picture selected = catalog.resolve(project, kind, row.appearances.get(kind));
        boolean usable = selected.origin() != Picture.Origin.GENERATED
                && Assets.exists(selected.inventory()) && Assets.exists(selected.world());
        return usable ? selected : catalog.builtIn(kind).get(0);
    }

    // ---------------------------------------------------------------- cassette

    private Raster cassetteInventory(Picture shell) throws IOException {
        Mask mask = mask("Inventory/Cassette/Item_NM_Cassette_Mask.png");
        Raster result = perspectiveCover(mask).masked(mask);
        result.draw(fit(Images.load(shell.inventory()), mask).masked(mask.inverted()), 0, 0);
        return result;
    }

    private Raster cassetteWorld(Picture shell) throws IOException {
        Mask mask = mask("World/Cassette/Cassette_World_Mask.png");
        Mask outerMask = mask("World/Cassette/Cassette_World_Outer_Mask.png");
        Raster outer = template("World/Cassette/Cassette_World_Outer.png");
        Raster result = squareCoverOnMask(mask, true).masked(mask);
        result.draw(fit(Images.load(shell.world()), mask).masked(outerMask), 0, 0);
        result.draw(outer.masked(outer.alpha().minus(outerMask)), 0, 0);
        result = shade(result, template("World/Cassette/Cassette_World_Overlay.png"));
        result.draw(template("World/Cassette/Cassette_World_Overlay_02.png"), 0, 0);
        return result;
    }

    private Raster caseInventory(Picture shell) throws IOException {
        Mask mask = mask("Inventory/CassetteCase/Item_NM_Case_Mask.png");
        Raster result = shift(shearedCover(cover.rotateLeft(), mask, 23, 40), mask, 0, 2).masked(mask);
        result.draw(template("Inventory/CassetteCase/Item_NM_Case_Outer.png").masked(mask.inverted()), 0, 0);
        result.draw(fit(Images.load(shell.inventory()), mask).masked(mask.inverted()), 0, 0);
        return result;
    }

    private Raster caseWorld(Picture shell) throws IOException {
        Mask mask = mask("World/CassetteCase/World_NM_CassetteCase_Mask.png");
        Raster result = squareCoverOnMask(mask, false).masked(mask);
        result.draw(template("World/CassetteCase/World_NM_CassetteCase_Outer.png"), 0, 0);
        result.draw(fit(Images.load(shell.world()), mask).masked(mask.inverted()), 0, 0);
        return result;
    }

    // ---------------------------------------------------------------- vinyl

    private Raster vinylInventory() throws IOException {
        Mask mask = mask("Inventory/Vinyl/Item_NM_Vinyl_Mask.png");
        Raster result = new Raster(mask.width, mask.height, averageColor).masked(mask);
        result.draw(template("Inventory/Vinyl/Item_NM_Vinyl_Outer.png"), 0, 0);
        return shade(result, template("Inventory/Vinyl/Item_NM_Vinyl_Overlay.png"));
    }

    private Raster vinylWorld() throws IOException {
        Mask mask = mask("World/Vinyl/World_NM_Vinyl_Mask.png");
        int labelSize = 68;
        Raster label = cover.centerSquare().resize(labelSize, labelSize, Filter.LANCZOS);
        Raster result = new Raster(mask.width, mask.height, averageColor);
        int[] position = centerOn(mask, labelSize);
        result.draw(label, position[0], position[1]);
        result = result.masked(mask);
        result.draw(template("World/Vinyl/World_NM_Vinyl_Outer.png"), 0, 0);
        return shade(result, template("World/Vinyl/World_NM_Vinyl_Overlay.png"));
    }

    private Raster jacketInventory() throws IOException {
        Mask mask = mask("Inventory/VinylJacket/Item_NM_Jacket_Mask.png");
        Raster result = shearedCover(cover, mask, 30, 46);
        Raster overlay = template("Inventory/VinylJacket/Item_NM_Jacket_Overlay.png")
                .resize(result.width, result.height, Filter.LANCZOS)
                .scaleAlpha(0.6);
        result.draw(overlay, 0, 0);
        return result.masked(mask);
    }

    /** The whole cover on a square of its average color. */
    private Raster jacketWorld() {
        int size = 1024;
        int[] visible = cover.alpha().bounds();
        Raster source = visible == null
                ? cover
                : cover.crop(visible[0], visible[1], visible[2] - visible[0], visible[3] - visible[1]);
        double scale = Math.min((double) size / source.width, (double) size / source.height);
        int width = Math.max(1, (int) Math.rint(source.width * scale));
        int height = Math.max(1, (int) Math.rint(source.height * scale));
        Raster result = new Raster(size, size, averageColor);
        result.draw(source.resize(width, height, Filter.LANCZOS), (size - width) / 2, (size - height) / 2);
        return result;
    }

    // ---------------------------------------------------------------- cd

    private Raster cdCoverInventory() throws IOException {
        Mask mask = mask("Inventory/CD/Item_NM_CDCover_Mask.png");
        Raster result = shift(shearedCover(cover, mask, 24, 40), mask, 2, 0).masked(mask);
        result.draw(template("Inventory/CD/Item_NM_CDCover_Outer.png"), 0, 0);
        return result;
    }

    private Raster cdCoverWorld() throws IOException {
        Mask mask = mask("World/CDCover/World_NM_CDCover_Mask.png");
        Raster result = squareCoverOnMask(mask, true).masked(mask);
        result.draw(template("World/CDCover/World_NM_CDCover_Outer.png"), 0, 0);
        return result;
    }

    // ---------------------------------------------------------------- building blocks

    private static Raster template(String name) throws IOException {
        return Images.load(Assets.reference("Mask/" + name));
    }

    private static Mask mask(String name) throws IOException {
        Raster image = template(name);
        Mask alpha = image.alpha();
        return alpha.bounds() != null ? alpha : image.luminance();
    }

    /** Darkens a picture with an overlay, one and a half times. */
    private static Raster shade(Raster base, Raster overlay) {
        Raster once = base.multiply(overlay);
        return once.blend(once.multiply(overlay), 0.5f);
    }

    /** Centers a picture on a canvas as large as the mask, and shrinks it if it does not fit. */
    private static Raster fit(Raster source, Mask canvas) {
        Raster scaled = source;
        if (source.width > canvas.width || source.height > canvas.height) {
            double aspect = (double) source.width / source.height;
            int width = canvas.width;
            int height = canvas.height;
            if ((double) width / height >= aspect) {
                width = Math.max(1, (int) Math.rint(height * aspect));
            } else {
                height = Math.max(1, (int) Math.rint(width / aspect));
            }
            scaled = source.resize(width, height, Filter.LANCZOS);
        }
        Raster result = new Raster(canvas.width, canvas.height);
        result.draw(scaled, (canvas.width - scaled.width) / 2, (canvas.height - scaled.height) / 2);
        return result;
    }

    private static int[] centerOn(Mask mask, int size) {
        int[] bounds = mask.bounds();
        return new int[] {(bounds[0] + bounds[2]) / 2 - size / 2, (bounds[1] + bounds[3]) / 2 - size / 2};
    }

    /** The middle of the cover, as wide or as high as the visible part of the mask. */
    private Raster squareCoverOnMask(Mask mask, boolean fitWidth) {
        int[] bounds = mask.bounds();
        int size = fitWidth ? bounds[2] - bounds[0] : bounds[3] - bounds[1];
        Raster square = cover.centerSquare().resize(size, size, Filter.LANCZOS);
        int[] position = centerOn(mask, size);
        Raster result = new Raster(mask.width, mask.height);
        result.paste(square, position[0], position[1]);
        return result;
    }

    /** The cover as seen on a cassette label in the inventory: turned, and narrower to the right. */
    private Raster perspectiveCover(Mask mask) {
        int edge = Math.max(mask.width, mask.height);
        int size = (int) Math.ceil(edge * 2.10);
        int maxSize = (int) Math.ceil(edge * 3.30);
        Raster square = cover.centerSquare();
        while (size <= maxSize) {
            Raster placed = place(turnAndTaper(square.resize(size, size, Filter.BILINEAR)), mask);
            if (covers(placed, mask, 0, 0)) {
                return placed;
            }
            size = (int) Math.ceil(size * 1.12);
        }
        return place(turnAndTaper(square.resize(maxSize, maxSize, Filter.BILINEAR)), mask);
    }

    private static Raster turnAndTaper(Raster square) {
        Raster rotated = square.rotate(25);
        double width = rotated.width;
        double height = rotated.height;
        double right = width - Math.max(1, Math.rint(width * 0.5));
        double inset = Math.max(1, Math.rint(height * 0.25));
        double[][] target = {{0, 0}, {right, inset}, {right, height - inset}, {0, height}};
        double[][] source = {{0, 0}, {width, 0}, {width, height}, {0, height}};
        return rotated.transform(rotated.width, rotated.height, perspective(source, target));
    }

    /** The coefficients that map the target corners back to the source corners. */
    private static double[] perspective(double[][] source, double[][] target) {
        double[][] rows = new double[8][];
        for (int i = 0; i < 4; i++) {
            double x = target[i][0];
            double y = target[i][1];
            double u = source[i][0];
            double v = source[i][1];
            rows[i * 2] = new double[] {x, y, 1, 0, 0, 0, -u * x, -u * y, u};
            rows[i * 2 + 1] = new double[] {0, 0, 0, x, y, 1, -v * x, -v * y, v};
        }
        for (int column = 0; column < 8; column++) {
            int pivot = column;
            for (int row = column + 1; row < 8; row++) {
                if (Math.abs(rows[row][column]) > Math.abs(rows[pivot][column])) {
                    pivot = row;
                }
            }
            double[] pivotRow = rows[pivot];
            rows[pivot] = rows[column];
            rows[column] = pivotRow;
            for (int row = 0; row < 8; row++) {
                if (row != column) {
                    double factor = rows[row][column] / pivotRow[column];
                    for (int i = column; i < 9; i++) {
                        rows[row][i] -= factor * pivotRow[i];
                    }
                }
            }
        }
        double[] solution = new double[8];
        for (int i = 0; i < 8; i++) {
            solution[i] = rows[i][8] / rows[i][i];
        }
        return solution;
    }

    /** The cover as seen on a case in the inventory: its right side is lower than its left side. */
    private static Raster shearedCover(Raster cover, Mask mask, int size, int maxSize) {
        Raster square = cover.centerSquare();
        for (; size < maxSize; size++) {
            Raster placed = place(shear(square.resize(size, size, Filter.BILINEAR)), mask);
            if (covers(placed, mask, 0, 0)) {
                return placed;
            }
        }
        return place(shear(square.resize(maxSize, maxSize, Filter.BILINEAR)), mask);
    }

    private static Raster shear(Raster image) {
        int drop = Math.max(1, (int) Math.rint(image.width / 3.0));
        Raster result = new Raster(image.width, image.height + drop);
        for (int x = 0; x < image.width; x++) {
            int offset = (int) Math.rint((double) x / Math.max(1, image.width - 1) * drop);
            result.draw(image.crop(x, 0, 1, image.height), x, offset);
        }
        return result;
    }

    /** Puts a picture on a canvas as large as the mask, as close to its center as the mask can be covered. */
    private static Raster place(Raster image, Mask mask) {
        int centerX = Math.floorDiv(mask.width - image.width, 2);
        int centerY = Math.floorDiv(mask.height - image.height, 2);
        int maxX = Math.max(0, image.width - mask.width);
        int maxY = Math.max(0, image.height - mask.height);
        int bestX = 0;
        int bestY = 0;
        int bestDistance = Integer.MAX_VALUE;
        for (int x = -maxX; x <= maxX; x++) {
            for (int y = -maxY; y <= maxY; y++) {
                // The nearest position wins, and among equally near ones that with the least change in height.
                int distance = (Math.abs(x) + Math.abs(y)) * 10_000 + Math.abs(y);
                if (distance < bestDistance && covers(image, mask, centerX + x, centerY + y)) {
                    bestX = x;
                    bestY = y;
                    bestDistance = distance;
                }
            }
        }
        Raster result = new Raster(mask.width, mask.height);
        result.draw(image, centerX + bestX, centerY + bestY);
        return result;
    }

    /** Moves a picture, or as far in that direction as it still covers the mask. */
    private static Raster shift(Raster image, Mask mask, int dx, int dy) {
        while ((dx != 0 || dy != 0) && !covers(image, mask, dx, dy)) {
            dx -= Integer.signum(dx);
            dy -= Integer.signum(dy);
        }
        Raster result = new Raster(image.width, image.height);
        result.draw(image, dx, dy);
        return result;
    }

    private static boolean covers(Raster image, Mask mask, int left, int top) {
        for (int y = 0; y < mask.height; y++) {
            for (int x = 0; x < mask.width; x++) {
                if (mask.data[y * mask.width + x] == 0) {
                    continue;
                }
                int imageX = x - left;
                int imageY = y - top;
                if (imageX < 0 || imageY < 0 || imageX >= image.width || imageY >= image.height
                        || image.alphaAt(imageX, imageY) <= COVERED_ALPHA) {
                    return false;
                }
            }
        }
        return true;
    }
}
