package gg.moonflower.etched.common.youtube;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Run only the bundled media tools, using fixed arguments. */
record YouTubeTools(Path downloader, Path deno, Path ffmpeg) {
    static String executable(String name) {
        return java.io.File.separatorChar == '\\' ? name + ".exe" : name;
    }

    static YouTubeTools in(Path directory) {
        Path root = directory.toAbsolutePath();
        return new YouTubeTools(root.resolve(executable("yt-dlp")), root.resolve(executable("deno")),
                root.resolve(executable("ffmpeg")));
    }

    boolean installed() {
        return List.of(downloader, deno, ffmpeg).stream().allMatch(path -> Files.isRegularFile(path) && Files.isExecutable(path));
    }

    void check() throws IOException, InterruptedException {
        probe(downloader, "--ignore-config", "--no-plugin-dirs", "--version");
        probe(deno, "--version");
        probe(ffmpeg, "-nostdin", "-f", "lavfi", "-i", "anullsrc", "-t", "0.1",
                "-c:a", "libmp3lame", "-f", "mp3", "pipe:1");
    }

    private static void probe(Path tool, String... args) throws IOException, InterruptedException {
        var command = new java.util.ArrayList<>(List.of(tool.toString()));
        command.addAll(List.of(args));
        var process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            if (!process.waitFor(15, TimeUnit.SECONDS) || process.exitValue() != 0)
                throw new IOException(tool.getFileName() + " could not run on this host");
        } finally {
            if (process.isAlive()) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.toHandle().destroyForcibly();
            }
        }
    }

    List<ProcessBuilder> pipeline(YouTubeLink video, YouTubeSettings settings) {
        return pipeline(video, settings, false);
    }

    List<ProcessBuilder> pipeline(YouTubeLink video, YouTubeSettings settings, boolean diagnostic) {
        // Never use a shell, a supplied URL, user configuration, or browser credentials.
        var fetch = new ProcessBuilder(downloader.toString(), "--ignore-config", "--no-plugin-dirs",
                "--no-cache-dir", "--no-playlist", "--quiet", diagnostic ? "--verbose" : "--no-warnings", "--no-progress",
                "--no-js-runtimes", "--js-runtimes", "deno:" + deno, "--ffmpeg-location", ffmpeg.toString(),
                "--socket-timeout", Integer.toString(settings.socketTimeoutSeconds()), "--retries", "1", "--extractor-retries", "1",
                "--match-filters", "!is_live & duration <= " + settings.maxDurationMinutes() * 60,
                "-f", "bestaudio[protocol=https]/best[protocol=https]", "-o", "-", "--",
                new YouTubeLink(video.id(), false).page().toString());
        var encode = new ProcessBuilder(ffmpeg.toString(), "-nostdin", "-hide_banner", "-loglevel", "error",
                "-protocol_whitelist", "pipe", "-i", "pipe:0", "-map", "0:a:0", "-vn",
                "-ac", settings.stereo() ? "2" : "1", "-ar", Integer.toString(settings.sampleRateHz()),
                "-c:a", "libmp3lame", "-b:a", settings.bitrateKbps() + "k", "-f", "mp3", "pipe:1");
        return List.of(fetch, encode.redirectError(ProcessBuilder.Redirect.DISCARD));
    }
}
