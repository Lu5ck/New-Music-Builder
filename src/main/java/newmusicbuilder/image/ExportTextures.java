package newmusicbuilder.image;

import java.io.IOException;
import java.nio.file.Path;
import newmusicbuilder.image.Raster.Filter;

/** Brings pictures into the sizes the game uses. */
public enum ExportTextures {
    INVENTORY(32, 32),
    WORLD(256, 256),
    /** Only the middle of the texture is mapped onto the cassette model. */
    WORLD_CASSETTE(256, 156),
    WORLD_LARGE(1024, 1024);

    private final int width;
    private final int height;

    ExportTextures(int width, int height) {
        this.width = width;
        this.height = height;
    }

    public void write(String source, Path target) throws IOException {
        Raster square = Poster.letterbox(Images.load(source)).resize(width, width, Filter.LANCZOS);
        Images.save(height == width ? square : square.crop(0, (width - height) / 2, width, height), target);
    }
}
