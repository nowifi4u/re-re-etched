package gg.moonflower.etched.common.youtube;

import net.neoforged.fml.loading.FMLPaths;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Installing these executables in the server's config directory opts in to playback. */
record YouTubeTools(Path downloader, Path deno, Path ffmpeg) {
    static YouTubeTools server() {
        return in(FMLPaths.CONFIGDIR.get().resolve("etched-youtube"));
    }

    static YouTubeTools in(Path directory) {
        String suffix = File.separatorChar == '\\' ? ".exe" : "";
        Path root = directory.toAbsolutePath();
        return new YouTubeTools(root.resolve("yt-dlp" + suffix), root.resolve("deno" + suffix),
                root.resolve("ffmpeg" + suffix));
    }

    boolean installed() {
        return List.of(downloader, deno, ffmpeg).stream().allMatch(path -> Files.isRegularFile(path) && Files.isExecutable(path));
    }

    List<ProcessBuilder> pipeline(YouTubeLink video) {
        // Never use a shell, a supplied URL, user configuration, or browser credentials.
        var fetch = new ProcessBuilder(downloader.toString(), "--ignore-config", "--no-plugin-dirs",
                "--no-cache-dir", "--no-playlist", "--quiet", "--no-warnings", "--no-progress",
                "--no-js-runtimes", "--js-runtimes", "deno:" + deno, "--ffmpeg-location", ffmpeg.toString(),
                "--socket-timeout", "10", "--retries", "1", "--extractor-retries", "1",
                "--match-filters", "!is_live & duration <= 21600",
                "-f", "bestaudio[protocol=https]/best[protocol=https]", "-o", "-", "--",
                new YouTubeLink(video.id(), false).page().toString());
        var encode = new ProcessBuilder(ffmpeg.toString(), "-nostdin", "-hide_banner", "-loglevel", "error",
                "-protocol_whitelist", "pipe", "-i", "pipe:0", "-map", "0:a:0", "-vn",
                "-ac", "2", "-ar", "44100", "-c:a", "libmp3lame", "-b:a", "128k", "-f", "mp3", "pipe:1");
        // Tool diagnostics can contain signed media URLs.
        return List.of(fetch.redirectError(ProcessBuilder.Redirect.DISCARD),
                encode.redirectError(ProcessBuilder.Redirect.DISCARD));
    }
}
