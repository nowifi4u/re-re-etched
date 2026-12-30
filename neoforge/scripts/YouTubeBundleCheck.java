package gg.moonflower.etched.common.youtube;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Smoke check for the packaged tools, using a local sine wave in place of a YouTube request. */
public final class YouTubeBundleCheck {
    public static void main(String[] args) throws Exception {
        System.out.println("Checking " + (YouTubeBundle.localClient() ? "local client" : "server") + " tools");
        var tools = YouTubeBundle.load(Path.of(args[0]));
        if (!tools.installed()) throw new IOException("Incomplete installation");
        tools.check();
        var pipeline = tools.pipeline(new YouTubeLink("abcdefghijk", false), YouTubeSettings.DEFAULT);
        var downloader = pipeline.get(0);
        downloader.command().add(1, "--version");
        if (downloader.inheritIO().start().waitFor() != 0) throw new IOException("yt-dlp failed");
        if (new ProcessBuilder(tools.deno().toString(), "--version").inheritIO().start().waitFor() != 0)
            throw new IOException("Deno failed");

        verifyAudio(tools, YouTubeSettings.DEFAULT, Path.of(args[0], "default.mp3"));
        verifyAudio(tools, new YouTubeSettings(true, 96, 48000, false, 25, 2, 10, 1, 5, 30, 7, 5, 120),
                Path.of(args[0], "custom.mp3"));
        String testId = System.getenv("YOUTUBE_TEST_ID");
        if (testId != null) {
            var online = tools.pipeline(new YouTubeLink(testId, false), YouTubeSettings.DEFAULT);
            online.forEach(command -> command.redirectError(ProcessBuilder.Redirect.INHERIT));
            var processes = ProcessBuilder.startPipeline(online);
            processes.get(0).getOutputStream().close();
            long bytes = processes.get(1).getInputStream().transferTo(OutputStream.nullOutputStream());
            for (var process : processes) {
                if (process.waitFor() != 0) throw new IOException("Online playback failed");
            }
            if (bytes == 0) throw new IOException("Empty online stream");
            System.out.println("PASS: received " + bytes + " bytes of online MP3");
        }
    }

    private static void verifyAudio(YouTubeTools tools, YouTubeSettings settings, Path output) throws Exception {
        var synthetic = new ProcessBuilder(tools.ffmpeg().toString(), "-loglevel", "error", "-f", "lavfi",
                "-i", "sine=frequency=440:duration=5", "-c:a", "libopus", "-f", "webm", "pipe:1");
        var encoder = tools.pipeline(new YouTubeLink("abcdefghijk", false), settings).get(1)
                .redirectOutput(output.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT);
        for (var process : ProcessBuilder.startPipeline(List.of(synthetic, encoder))) {
            if (process.waitFor() != 0) throw new IOException("FFmpeg pipeline failed");
        }
        var inspect = new ProcessBuilder(tools.ffmpeg().toString(), "-hide_banner", "-i", output.toString(),
                "-f", "null", "-").redirectErrorStream(true).start();
        String report = new String(inspect.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        if (inspect.waitFor() != 0 || !report.contains(settings.sampleRateHz() + " Hz, " + (settings.stereo() ? "stereo" : "mono"))
                || Math.abs(Files.size(output) - settings.bitrateKbps() * 625L) > 2000)
            throw new IOException("Unexpected MP3 output for " + settings.quality() + "\n" + report);
        System.out.println("PASS: synthetic WebM to MP3, " + settings.quality() + ", " + Files.size(output) + " bytes");
    }
}
