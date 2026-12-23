package newmusicbuilder.image;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.image.Raster.Filter;

/** Square pictures for the mod list and the workshop, optionally with the name of the mod on them. */
public final class Poster {
    private static final int SIZE = 1024;
    private static final int MARGIN = SIZE / 32;
    private static final int PADDING = SIZE / 40;
    private static final int OUTLINE = SIZE / 180;
    private static final int LINE_SPACING = SIZE / 192 - 1;
    private static final int LOGO_GAP = SIZE / 48;
    private static final int MIN_FONT_SIZE = SIZE / 34;
    private static final int MAX_FONT_SIZE = SIZE / 8;
    private static final int MAX_LINES = 6;
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);

    private final Raster source;

    private Poster(Raster source) {
        this.source = source;
    }

    /** @param imagePath the picture, or an empty string for a transparent background */
    public static Poster create(String imagePath, String modName, boolean writeName) throws IOException {
        Raster image = imagePath.isEmpty() ? new Raster(SIZE, SIZE) : letterbox(Images.load(imagePath));
        if (!writeName || modName.isBlank()) {
            return new Poster(image);
        }
        return new Poster(drawName(image.resize(SIZE, SIZE, Filter.LANCZOS), modName.strip()));
    }

    public void save(Path target, int size) throws IOException {
        Images.save(source.resize(size, size, Filter.LANCZOS), target);
    }

    public BufferedImage preview(int size) {
        return Images.toBufferedImage(source.resize(size, size, Filter.LANCZOS));
    }

    static Raster letterbox(Raster image) {
        int size = Math.max(image.width, image.height);
        Raster canvas = new Raster(size, size);
        canvas.paste(image, (size - image.width) / 2, (size - image.height) / 2);
        return canvas;
    }

    /** Writes the name into the lower right quarter, with the New Music logo above it. */
    private static Raster drawName(Raster background, String name) throws IOException {
        int left = SIZE / 2;
        int top = (int) (SIZE * 0.58);
        int right = SIZE - MARGIN;
        int bottom = SIZE - MARGIN;
        int maxWidth = right - left - PADDING * 2;
        int maxHeight = bottom - top - PADDING * 2;

        Raster logo = Images.load(Assets.reference("NewMusicLogo.png"));
        logo = scaleToWidth(logo, Math.min(maxWidth, SIZE / 3));

        Font font = loadFont(name);
        TextBlock text = null;
        for (int size = MAX_FONT_SIZE; size >= MIN_FONT_SIZE; size--) {
            text = new TextBlock(wrap(name, font.deriveFont((float) size), maxWidth), font.deriveFont((float) size));
            if (text.width() <= maxWidth && text.height() + logo.height + LOGO_GAP <= maxHeight) {
                break;
            }
        }
        int spaceForLogo = (int) (maxHeight - text.height() - LOGO_GAP);
        if (spaceForLogo < logo.height) {
            // The name is long even in the smallest size.
            logo = scaleToWidth(logo, Math.max(1, logo.width * Math.max(1, spaceForLogo) / logo.height));
        }

        int textTop = (int) Math.max(top + PADDING, bottom - PADDING - text.height());
        int logoTop = Math.max(top + PADDING, textTop - LOGO_GAP - logo.height);
        background.draw(logo, right - PADDING - logo.width, logoTop);

        BufferedImage image = Images.toBufferedImage(background);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        graphics.translate(right - PADDING - text.width(), textTop);
        text.draw(graphics);
        graphics.dispose();
        return Images.fromImage(image);
    }

    private static Raster scaleToWidth(Raster image, int width) {
        int height = Math.max(1, (int) Math.rint((double) image.height * width / image.width));
        return image.resize(width, height, Filter.LANCZOS);
    }

    private static Font loadFont(String text) {
        for (String file : new String[] {"Nasalization Rg.otf", "Orbitron-VariableFont_wght.ttf"}) {
            try (InputStream stream = Assets.open(Assets.reference("fonts/" + file))) {
                Font font = Font.createFont(Font.TRUETYPE_FONT, stream);
                if (font.canDisplayUpTo(text) == -1) {
                    return font;
                }
            } catch (IOException | FontFormatException e) {
                // Try the next one.
            }
        }
        // Covers other scripts with whatever is installed.
        return new Font(Font.SANS_SERIF, Font.BOLD, 12);
    }

    private static double textWidth(String text, Font font) {
        return font.getStringBounds(text, CONTEXT).getWidth();
    }

    private static List<String> wrap(String text, Font font, int maxWidth) {
        List<String> lines = split(text, font, maxWidth);
        if (font.getSize() > MIN_FONT_SIZE || lines.size() <= MAX_LINES) {
            return lines;
        }
        List<String> shortened = new ArrayList<>(lines.subList(0, MAX_LINES));
        shortened.set(MAX_LINES - 1, shortened.get(MAX_LINES - 1) + "...");
        return shortened;
    }

    private static List<String> split(String text, Font font, int maxWidth) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.split("\\s+")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (textWidth(longer, font) <= maxWidth) {
                line = longer;
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line);
            }
            line = word;
            while (textWidth(line, font) > maxWidth && line.codePointCount(0, line.length()) > 1) {
                int end = line.length();
                while (end > 1 && textWidth(line.substring(0, end), font) > maxWidth) {
                    end = line.offsetByCodePoints(end, -1);
                }
                end = Math.max(end, line.offsetByCodePoints(0, 1));
                lines.add(line.substring(0, end));
                line = line.substring(end);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line);
        }
        return lines;
    }

    /** Right-aligned lines as outlines, placed so that the outer edge starts at 0, 0. */
    private static final class TextBlock {
        private static final BasicStroke STROKE =
                new BasicStroke(OUTLINE * 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

        private final Path2D outlines = new Path2D.Double();
        private final Rectangle2D bounds;

        TextBlock(List<String> lines, Font font) {
            double lineHeight = font.getLineMetrics("A", CONTEXT).getAscent() + OUTLINE * 2 + LINE_SPACING;
            double baseline = 0;
            for (String line : lines) {
                Shape shape = font.layoutGlyphVector(CONTEXT, line.toCharArray(), 0, line.length(), Font.LAYOUT_LEFT_TO_RIGHT)
                        .getOutline();
                outlines.append(
                        AffineTransform.getTranslateInstance(-shape.getBounds2D().getMaxX(), baseline)
                                .createTransformedShape(shape),
                        false);
                baseline += lineHeight;
            }
            Rectangle2D shape = outlines.getBounds2D();
            bounds = new Rectangle2D.Double(shape.getX() - OUTLINE, shape.getY() - OUTLINE,
                    shape.getWidth() + OUTLINE * 2, shape.getHeight() + OUTLINE * 2);
        }

        double width() {
            return bounds.getWidth();
        }

        double height() {
            return bounds.getHeight();
        }

        void draw(Graphics2D graphics) {
            graphics.translate(-bounds.getX(), -bounds.getY());
            graphics.setColor(new Color(46, 46, 46));
            graphics.setStroke(STROKE);
            graphics.draw(outlines);
            graphics.setColor(Color.WHITE);
            graphics.fill(outlines);
        }
    }
}
