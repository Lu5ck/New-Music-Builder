package newmusicbuilder.audio;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import newmusicbuilder.AppDirs;

/** Runs ffmpeg, which reads all the supported audio formats and writes Ogg Vorbis. */
public final class Ffmpeg {
    private static final Pattern DURATION = Pattern.compile("Duration: (\\d+):(\\d+):(\\d+(?:\\.\\d+)?)");
    private static final Pattern PEAK = Pattern.compile("Peak level dB: (-?\\d+(?:\\.\\d+)?)");
    private static final Pattern MONO = Pattern.compile("Stream #0:.* Audio: .*, (mono|1 channels),");
    private static final Pattern POSITION = Pattern.compile("out_time_us=(\\d+)");
    private static final int ERROR_LINES = 4;

    private static String executable;

    private final Set<Process> running = ConcurrentHashMap.newKeySet();
    private volatile boolean cancelled;

    /** Stops everything this instance is doing, for good. */
    public void cancel() {
        cancelled = true;
        running.forEach(Process::destroyForcibly);
    }

    /** The length of an audio file as HH:MM:SS, or an empty string when it is unknown. */
    public String duration(Path file) {
        String[] duration = {""};
        try {
            run(line -> {
                Matcher matcher = DURATION.matcher(line);
                if (duration[0].isEmpty() && matcher.find()) {
                    long seconds = Math.round(Integer.parseInt(matcher.group(1)) * 3600
                            + Integer.parseInt(matcher.group(2)) * 60
                            + Double.parseDouble(matcher.group(3)));
                    duration[0] = String.format(
                            Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
                }
            }, "-i", file.toString());
        } catch (IOException e) {
            // ffmpeg reports a missing output file here, after it has printed what we need.
        }
        return duration[0];
    }

    /**
     * Converts the first audio stream of a file to stereo Ogg Vorbis.
     *
     * @param quality 0 to 10
     * @param seconds length of the song, for the progress, or 0 when it is unknown
     * @param progress receives percentages
     */
    public void convert(Path source, Path target, int sampleRate, double quality, int seconds, IntConsumer progress)
            throws IOException {
        double[] peak = {0};
        boolean[] mono = {false};
        run(line -> {
            mono[0] |= MONO.matcher(line).find();
            Matcher matcher = PEAK.matcher(line);
            if (matcher.find()) {
                peak[0] = Double.parseDouble(matcher.group(1));
            }
            reportPosition(line, seconds, position -> progress.accept(position * 35 / 100));
        }, "-i", source.toString(), "-map", "0:a:0", "-progress", "pipe:1",
                "-af", "astats=measure_overall=Peak_level:measure_perchannel=none", "-f", "null", "-");

        List<String> arguments = new ArrayList<>(List.of("-y", "-i", source.toString(),
                "-map", "0:a:0", "-map_metadata", "-1", "-progress", "pipe:1"));
        List<String> filters = new ArrayList<>();
        if (mono[0]) {
            // Without this, ffmpeg lowers the volume when it makes two channels out of one.
            filters.add("pan=stereo|c0=c0|c1=c0");
        }
        if (peak[0] > 0) {
            // Lossy sources can decode to more than full scale, which would be cut off.
            filters.add(String.format(Locale.ROOT, "volume=%.6f", 0.98 / Math.pow(10, peak[0] / 20)));
        }
        if (!filters.isEmpty()) {
            arguments.addAll(List.of("-af", String.join(",", filters)));
        }
        arguments.addAll(List.of("-ar", Integer.toString(sampleRate), "-ac", "2", "-c:a", "libvorbis",
                "-q:a", String.format(Locale.ROOT, "%.2f", quality), "-f", "ogg", target.toString()));
        Files.createDirectories(target.getParent());
        run(line -> reportPosition(line, seconds, position -> progress.accept(35 + position * 65 / 100)),
                arguments.toArray(String[]::new));
    }

    private static void reportPosition(String line, int seconds, IntConsumer progress) {
        Matcher matcher = POSITION.matcher(line);
        if (seconds > 0 && matcher.lookingAt()) {
            progress.accept((int) Math.min(100, Long.parseLong(matcher.group(1)) / 10_000 / seconds));
        }
    }

    private void run(Consumer<String> output, String... arguments) throws IOException {
        List<String> command = new ArrayList<>(List.of(executable(), "-hide_banner", "-nostdin", "-nostats"));
        command.addAll(Arrays.asList(arguments));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        running.add(process);
        Deque<String> lastLines = new ArrayDeque<>();
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            if (cancelled) {
                process.destroyForcibly();
            }
            for (String line; (line = reader.readLine()) != null; ) {
                output.accept(line);
                if (!line.matches("\\w+=.*")) {
                    lastLines.addLast(line.strip());
                    if (lastLines.size() > ERROR_LINES) {
                        lastLines.removeFirst();
                    }
                }
            }
            if (process.waitFor() != 0 && !cancelled) {
                throw new IOException(String.join(" / ", lastLines));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            cancelled = true;
        } catch (IOException e) {
            if (!cancelled) {
                throw e;
            }
        } finally {
            process.destroyForcibly();
            running.remove(process);
        }
        if (cancelled) {
            throw new CancellationException();
        }
    }

    // ---------------------------------------------------------------- finding ffmpeg

    /** Uses the environment variable NMB_FFMPEG, the bundled ffmpeg, or an installed one, in this order. */
    private static synchronized String executable() throws IOException {
        if (executable == null) {
            String configured = System.getenv("NMB_FFMPEG");
            if (configured != null && !configured.isBlank()) {
                executable = configured;
            } else {
                URL bundled = Ffmpeg.class.getResource("/ws/schild/jave/nativebin/" + bundledName());
                executable = bundled == null ? "ffmpeg" : unpack(bundled).toString();
            }
        }
        return executable;
    }

    private static String bundledName() {
        boolean arm = System.getProperty("os.arch").equals("aarch64");
        if (AppDirs.isWindows()) {
            return "ffmpeg-amd64.exe";
        }
        if (AppDirs.isMac()) {
            return arm ? "ffmpeg-aarch64-osx" : "ffmpeg-x86_64-osx";
        }
        return arm ? "ffmpeg-aarch64" : "ffmpeg-amd64";
    }

    private static Path unpack(URL resource) throws IOException {
        long size = resource.openConnection().getContentLengthLong();
        Path target = AppDirs.state().resolve("bin").resolve(size + "-" + bundledName());
        if (Files.isRegularFile(target) && Files.size(target) == size) {
            return target;
        }
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), "ffmpeg", ".tmp");
        try (InputStream stream = resource.openStream()) {
            Files.copy(stream, temporary, StandardCopyOption.REPLACE_EXISTING);
            temporary.toFile().setExecutable(true);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return target;
    }
}
