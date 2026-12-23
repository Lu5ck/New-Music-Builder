package newmusicbuilder.image;

/**
 * An 8-bit RGBA picture with the drawing operations the texture templates need.
 *
 * <p>The arithmetic follows Pillow, which the Python version used, including how it rounds. The
 * templates were tuned against it, and it lets the tests compare both versions pixel by pixel.
 */
final class Raster {
    final int width;
    final int height;
    /** Four bytes per pixel: red, green, blue, alpha. */
    final byte[] data;

    Raster(int width, int height) {
        this.width = width;
        this.height = height;
        this.data = new byte[width * height * 4];
    }

    Raster(int width, int height, int[] color) {
        this(width, height);
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) color[i & 3];
        }
    }

    Raster copy() {
        Raster copy = new Raster(width, height);
        System.arraycopy(data, 0, copy.data, 0, data.length);
        return copy;
    }

    int get(int index) {
        return data[index] & 0xFF;
    }

    int alphaAt(int x, int y) {
        return data[(y * width + x) * 4 + 3] & 0xFF;
    }

    Mask alpha() {
        Mask mask = new Mask(width, height);
        for (int i = 0; i < mask.data.length; i++) {
            mask.data[i] = data[i * 4 + 3];
        }
        return mask;
    }

    /** Brightness of every pixel, ignoring alpha. */
    Mask luminance() {
        Mask mask = new Mask(width, height);
        for (int i = 0; i < mask.data.length; i++) {
            int p = i * 4;
            mask.data[i] = (byte) ((get(p) * 19595 + get(p + 1) * 38470 + get(p + 2) * 7471 + 0x8000) >> 16);
        }
        return mask;
    }

    Raster withAlpha(Mask alpha) {
        Raster result = copy();
        for (int i = 0; i < alpha.data.length; i++) {
            result.data[i * 4 + 3] = alpha.data[i];
        }
        return result;
    }

    /** Parts outside of this picture become transparent. */
    Raster crop(int left, int top, int cropWidth, int cropHeight) {
        Raster result = new Raster(cropWidth, cropHeight);
        int fromX = Math.max(0, -left);
        int toX = Math.min(cropWidth, width - left);
        for (int y = Math.max(0, -top); y < Math.min(cropHeight, height - top) && fromX < toX; y++) {
            System.arraycopy(data, ((y + top) * width + left + fromX) * 4,
                    result.data, (y * cropWidth + fromX) * 4, (toX - fromX) * 4);
        }
        return result;
    }

    Raster centerSquare() {
        int size = Math.min(width, height);
        return crop((width - size) / 2, (height - size) / 2, size, size);
    }

    /** A quarter turn counter-clockwise. */
    Raster rotateLeft() {
        Raster result = new Raster(height, width);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                System.arraycopy(data, (y * width + x) * 4, result.data, ((width - 1 - x) * height + y) * 4, 4);
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- compositing

    /** Draws another picture on top of this one. */
    void draw(Raster source, int left, int top) {
        for (int y = Math.max(0, -top); y < Math.min(source.height, height - top); y++) {
            for (int x = Math.max(0, -left); x < Math.min(source.width, width - left); x++) {
                blendOver(source, (y * source.width + x) * 4, ((y + top) * width + x + left) * 4);
            }
        }
    }

    private void blendOver(Raster source, int from, int to) {
        int sourceAlpha = source.get(from + 3);
        if (sourceAlpha == 0) {
            return;
        }
        int blend = get(to + 3) * (255 - sourceAlpha);
        int outAlpha = sourceAlpha * 255 + blend;
        int sourceWeight = (int) ((long) sourceAlpha * 255 * 255 * 128 / outAlpha);
        int targetWeight = 255 * 128 - sourceWeight;
        for (int c = 0; c < 3; c++) {
            int value = source.get(from + c) * sourceWeight + get(to + c) * targetWeight;
            data[to + c] = (byte) (shiftForDivide(value + (0x80 << 7)) >> 7);
        }
        data[to + 3] = (byte) shiftForDivide(outAlpha + 0x80);
    }

    /** Copies another picture into this one, mixing all channels by the alpha of that picture. */
    void paste(Raster source, int left, int top) {
        for (int y = Math.max(0, -top); y < Math.min(source.height, height - top); y++) {
            for (int x = Math.max(0, -left); x < Math.min(source.width, width - left); x++) {
                int from = (y * source.width + x) * 4;
                int to = ((y + top) * width + x + left) * 4;
                int alpha = source.get(from + 3);
                for (int c = 0; c < 4; c++) {
                    data[to + c] = (byte) mix(get(to + c), source.get(from + c), alpha);
                }
            }
        }
    }

    /** Multiplies the colors with an overlay, as far as the overlay is opaque. Keeps the alpha. */
    Raster multiply(Raster overlay) {
        Raster result = copy();
        for (int p = 0; p < data.length; p += 4) {
            for (int c = 0; c < 3; c++) {
                int multiplied = multiply(get(p + c), overlay.get(p + c));
                result.data[p + c] = (byte) mix(get(p + c), multiplied, overlay.get(p + 3));
            }
        }
        return result;
    }

    /** Mixes the colors with those of another picture. Keeps the alpha. */
    Raster blend(Raster other, float ratio) {
        Raster result = copy();
        for (int p = 0; p < data.length; p += 4) {
            for (int c = 0; c < 3; c++) {
                int value = get(p + c);
                result.data[p + c] = (byte) (int) (value + ratio * (other.get(p + c) - value));
            }
        }
        return result;
    }

    /** Makes everything transparent that the mask does not cover. */
    Raster masked(Mask mask) {
        Raster result = copy();
        for (int i = 0; i < mask.data.length; i++) {
            result.data[i * 4 + 3] = (byte) multiply(get(i * 4 + 3), mask.data[i] & 0xFF);
        }
        return result;
    }

    Raster scaleAlpha(double factor) {
        Raster result = copy();
        for (int p = 3; p < data.length; p += 4) {
            result.data[p] = (byte) (int) Math.rint(get(p) * factor);
        }
        return result;
    }

    /** The average color of the visible pixels, opaque; transparent when nothing is visible. */
    int[] averageColor() {
        double[] sum = new double[3];
        double weight = 0;
        for (int p = 0; p < data.length; p += 4) {
            int alpha = get(p + 3);
            weight += alpha;
            for (int c = 0; c < 3; c++) {
                sum[c] += get(p + c) * (double) alpha;
            }
        }
        if (weight == 0) {
            return new int[4];
        }
        return new int[] {
            (int) Math.rint(sum[0] / weight), (int) Math.rint(sum[1] / weight), (int) Math.rint(sum[2] / weight), 255
        };
    }

    // ---------------------------------------------------------------- resizing

    enum Filter {
        BILINEAR(1) {
            @Override
            double weight(double x) {
                x = Math.abs(x);
                return x < 1 ? 1 - x : 0;
            }
        },
        LANCZOS(3) {
            @Override
            double weight(double x) {
                return -3 <= x && x < 3 ? sinc(x) * sinc(x / 3) : 0;
            }
        };

        final double support;

        Filter(double support) {
            this.support = support;
        }

        abstract double weight(double x);

        private static double sinc(double x) {
            return x == 0 ? 1 : Math.sin(x * Math.PI) / (x * Math.PI);
        }
    }

    Raster resize(int newWidth, int newHeight, Filter filter) {
        if (newWidth == width && newHeight == height) {
            return copy();
        }
        Raster result = premultiplied();
        if (newWidth != width) {
            result = result.resample(newWidth, filter, true);
        }
        if (newHeight != height) {
            result = result.resample(newHeight, filter, false);
        }
        return result.unpremultiplied();
    }

    private Raster resample(int newSize, Filter filter, boolean horizontal) {
        int size = horizontal ? width : height;
        Raster result = horizontal ? new Raster(newSize, height) : new Raster(width, newSize);
        int step = horizontal ? 4 : width * 4;
        int lineStep = horizontal ? width * 4 : 4;
        int resultStep = horizontal ? 4 : width * 4;
        int resultLineStep = horizontal ? newSize * 4 : 4;
        int lines = horizontal ? height : width;

        double scale = (double) size / newSize;
        double filterScale = Math.max(scale, 1);
        double support = filter.support * filterScale;
        for (int target = 0; target < newSize; target++) {
            double center = (target + 0.5) * scale;
            int first = Math.max(0, (int) (center - support + 0.5));
            int count = Math.min(size, (int) (center + support + 0.5)) - first;
            double[] weights = new double[count];
            double total = 0;
            for (int i = 0; i < count; i++) {
                weights[i] = filter.weight((first + i - center + 0.5) / filterScale);
                total += weights[i];
            }
            int[] fixed = new int[count];
            for (int i = 0; i < count; i++) {
                double weight = total == 0 ? weights[i] : weights[i] / total;
                fixed[i] = (int) (weight * (1 << 22) + (weight < 0 ? -0.5 : 0.5));
            }
            for (int line = 0; line < lines; line++) {
                int from = line * lineStep + first * step;
                int to = line * resultLineStep + target * resultStep;
                for (int c = 0; c < 4; c++) {
                    int sum = 1 << 21;
                    for (int i = 0, p = from + c; i < count; i++, p += step) {
                        sum += (data[p] & 0xFF) * fixed[i];
                    }
                    result.data[to + c] = (byte) clip(sum >> 22);
                }
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- transforming

    /** Rotates counter-clockwise by an angle in degrees; the result is large enough for all corners. */
    Raster rotate(double degrees) {
        double angle = -Math.toRadians(degrees);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double centerX = width / 2.0;
        double centerY = height / 2.0;
        double offsetX = cos * -centerX + sin * -centerY + centerX;
        double offsetY = -sin * -centerX + cos * -centerY + centerY;

        double minX = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (int[] corner : new int[][] {{0, 0}, {width, 0}, {width, height}, {0, height}}) {
            double x = cos * corner[0] + sin * corner[1] + offsetX;
            double y = -sin * corner[0] + cos * corner[1] + offsetY;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
        int newWidth = (int) (Math.ceil(maxX) - Math.floor(minX));
        int newHeight = (int) (Math.ceil(maxY) - Math.floor(minY));
        double shiftX = -(newWidth - width) / 2.0;
        double shiftY = -(newHeight - height) / 2.0;
        return transform(newWidth, newHeight, new double[] {
            cos, sin, cos * shiftX + sin * shiftY + offsetX,
            -sin, cos, -sin * shiftX + cos * shiftY + offsetY,
            0, 0
        });
    }

    /**
     * Fetches every pixel of the result from {@code (m0 x + m1 y + m2) / (m6 x + m7 y + 1)},
     * {@code (m3 x + m4 y + m5) / (m6 x + m7 y + 1)}.
     */
    Raster transform(int newWidth, int newHeight, double[] m) {
        Raster source = premultiplied();
        Raster result = new Raster(newWidth, newHeight);
        for (int y = 0; y < newHeight; y++) {
            for (int x = 0; x < newWidth; x++) {
                double inX = x + 0.5;
                double inY = y + 0.5;
                double divisor = m[6] * inX + m[7] * inY + 1;
                source.sample((m[0] * inX + m[1] * inY + m[2]) / divisor, (m[3] * inX + m[4] * inY + m[5]) / divisor,
                        result.data, (y * newWidth + x) * 4);
            }
        }
        return result.unpremultiplied();
    }

    private void sample(double x, double y, byte[] target, int to) {
        if (!(x >= 0 && x < width && y >= 0 && y < height)) {
            return;
        }
        x -= 0.5;
        y -= 0.5;
        int left = (int) Math.floor(x);
        int top = (int) Math.floor(y);
        double dx = x - left;
        double dy = y - top;
        int x0 = Math.max(left, 0) * 4;
        int x1 = Math.min(left + 1, width - 1) * 4;
        int upper = Math.max(top, 0) * width * 4;
        int lower = Math.min(top + 1, height - 1) * width * 4;
        for (int c = 0; c < 4; c++) {
            double v1 = get(upper + x0 + c) + (get(upper + x1 + c) - get(upper + x0 + c)) * dx;
            double v2 = get(lower + x0 + c) + (get(lower + x1 + c) - get(lower + x0 + c)) * dx;
            target[to + c] = (byte) (int) (v1 + (v2 - v1) * dy);
        }
    }

    // ---------------------------------------------------------------- arithmetic

    private Raster premultiplied() {
        Raster result = copy();
        for (int p = 0; p < data.length; p += 4) {
            int alpha = get(p + 3);
            for (int c = 0; c < 3; c++) {
                result.data[p + c] = (byte) multiply(get(p + c), alpha);
            }
        }
        return result;
    }

    private Raster unpremultiplied() {
        for (int p = 0; p < data.length; p += 4) {
            int alpha = get(p + 3);
            if (alpha != 0 && alpha != 255) {
                for (int c = 0; c < 3; c++) {
                    data[p + c] = (byte) clip(255 * get(p + c) / alpha);
                }
            }
        }
        return this;
    }

    private static int multiply(int a, int b) {
        return shiftForDivide(a * b + 128);
    }

    private static int mix(int target, int source, int ratio) {
        return shiftForDivide(target * (255 - ratio) + source * ratio + 128);
    }

    /** Divides by 255. */
    private static int shiftForDivide(int value) {
        return ((value >> 8) + value) >> 8;
    }

    private static int clip(int value) {
        return Math.max(0, Math.min(255, value));
    }

    /** A picture with a single channel. */
    static final class Mask {
        final int width;
        final int height;
        final byte[] data;

        Mask(int width, int height) {
            this.width = width;
            this.height = height;
            this.data = new byte[width * height];
        }

        Mask inverted() {
            Mask result = new Mask(width, height);
            for (int i = 0; i < data.length; i++) {
                result.data[i] = (byte) (255 - (data[i] & 0xFF));
            }
            return result;
        }

        Mask minus(Mask other) {
            Mask result = new Mask(width, height);
            for (int i = 0; i < data.length; i++) {
                result.data[i] = (byte) Math.max(0, (data[i] & 0xFF) - (other.data[i] & 0xFF));
            }
            return result;
        }

        /** Left, top, right and bottom of the area that is not zero, or null when everything is. */
        int[] bounds() {
            int[] bounds = {width, height, 0, 0};
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (data[y * width + x] != 0) {
                        bounds[0] = Math.min(bounds[0], x);
                        bounds[1] = Math.min(bounds[1], y);
                        bounds[2] = Math.max(bounds[2], x + 1);
                        bounds[3] = Math.max(bounds[3], y + 1);
                    }
                }
            }
            return bounds[2] == 0 ? null : bounds;
        }
    }
}
