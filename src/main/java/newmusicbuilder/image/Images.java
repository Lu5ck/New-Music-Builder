package newmusicbuilder.image;

import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.IndexColorModel;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import newmusicbuilder.assets.Assets;

/** Loads and saves pictures. */
public final class Images {
    /** File name extensions that can be opened. */
    public static final String[] EXTENSIONS = {"png", "jpg", "jpeg", "webp", "bmp", "gif"};

    static {
        ImageIO.setUseCache(false);
    }

    private Images() {}

    private static BufferedImage read(String reference) throws IOException {
        BufferedImage image;
        try (InputStream stream = Assets.open(reference)) {
            image = ImageIO.read(stream);
        } catch (RuntimeException e) {
            // Damaged files make some of the decoders fail in all sorts of ways.
            throw new IOException("Cannot read the picture " + reference, e);
        }
        if (image == null) {
            throw new IOException("This picture format is not supported: " + reference);
        }
        return image;
    }

    /** A picture shrunk or enlarged to fit into a square. */
    public static BufferedImage thumbnail(String reference, int size) throws IOException {
        return toBufferedImage(Poster.letterbox(load(reference)).resize(size, size, Raster.Filter.LANCZOS));
    }

    static Raster load(String reference) throws IOException {
        BufferedImage image = read(reference);
        ColorModel colors = image.getColorModel();
        if (!(colors instanceof IndexColorModel) && colors.getColorSpace().getType() == ColorSpace.TYPE_GRAY) {
            // Java would brighten gray pictures, because it treats them as linear light.
            Raster result = new Raster(image.getWidth(), image.getHeight());
            int shift = colors.getComponentSize(0) - 8;
            boolean hasAlpha = colors.getTransparency() != Transparency.OPAQUE;
            for (int y = 0, p = 0; y < result.height; y++) {
                for (int x = 0; x < result.width; x++, p += 4) {
                    int gray = scaleToByte(image.getRaster().getSample(x, y, 0), shift);
                    int alpha = hasAlpha ? scaleToByte(image.getRaster().getSample(x, y, 1), shift) : 255;
                    Arrays.fill(result.data, p, p + 3, (byte) gray);
                    result.data[p + 3] = (byte) alpha;
                }
            }
            return result;
        }
        return fromImage(image);
    }

    private static int scaleToByte(int value, int shift) {
        return shift >= 0 ? value >> shift : value * 255 / ((1 << (8 + shift)) - 1);
    }

    static BufferedImage toBufferedImage(Raster raster) {
        BufferedImage image = new BufferedImage(raster.width, raster.height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0, p = 0; y < raster.height; y++) {
            for (int x = 0; x < raster.width; x++, p += 4) {
                image.setRGB(x, y, raster.get(p + 3) << 24 | raster.get(p) << 16 | raster.get(p + 1) << 8 | raster.get(p + 2));
            }
        }
        return image;
    }

    static Raster fromImage(BufferedImage image) {
        Raster raster = new Raster(image.getWidth(), image.getHeight());
        int[] line = new int[raster.width];
        for (int y = 0, p = 0; y < raster.height; y++) {
            image.getRGB(0, y, raster.width, 1, line, 0, raster.width);
            for (int argb : line) {
                raster.data[p++] = (byte) (argb >> 16);
                raster.data[p++] = (byte) (argb >> 8);
                raster.data[p++] = (byte) argb;
                raster.data[p++] = (byte) (argb >> 24);
            }
        }
        return raster;
    }

    static void save(Raster raster, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        if (!ImageIO.write(toBufferedImage(raster), "png", target.toFile())) {
            throw new IOException("Cannot write " + target);
        }
    }
}
