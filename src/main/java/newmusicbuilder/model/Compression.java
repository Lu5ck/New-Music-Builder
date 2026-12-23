package newmusicbuilder.model;

/** Audio compression presets. The level is what project files store. */
public enum Compression {
    LOWEST("Lowest", 0.20),
    LOW("Low", 0.35),
    MEDIUM("Medium", 0.50),
    HIGH("High", 0.65),
    HIGHEST("Highest", 0.80);

    public final String label;
    public final double level;

    Compression(String label, double level) {
        this.label = label;
        this.level = level;
    }

    /** Vorbis quality on the 0-10 scale of the encoder. */
    public double vorbisQuality() {
        return Math.round((1.0 - level) * 100) / 10.0;
    }

    public static Compression nearest(double level) {
        Compression best = MEDIUM;
        double bestDistance = Double.MAX_VALUE;
        for (Compression preset : values()) {
            double distance = Math.abs(preset.level - level);
            // On a tie the stronger compression wins.
            if (distance <= bestDistance) {
                best = preset;
                bestDistance = distance;
            }
        }
        return best;
    }

    @Override
    public String toString() {
        return label;
    }
}
