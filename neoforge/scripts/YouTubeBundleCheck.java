package gg.moonflower.etched.common.youtube;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Linux smoke check for the packaged tools, using a local sine wave in place of a YouTube request. */
public final class YouTubeBundleCheck {
    public static void main(String[] args) throws Exception {
        var tools = YouTubeBundle.load(Path.of(args[0]));
        if (!tools.installed()) throw new IOException("Incomplete installation");
        tools.check();
        var pipeline = tools.pipeline(new YouTubeLink("abcdefghijk", false));
        var downloader = pipeline.get(0);
        downloader.command().add(1, "--version");
        if (downloader.inheritIO().start().waitFor() != 0) throw new IOException("yt-dlp failed");
        if (new ProcessBuilder(tools.deno().toString(), "--version").inheritIO().start().waitFor() != 0)
            throw new IOException("Deno failed");

        var synthetic = new ProcessBuilder(tools.ffmpeg().toString(), "-loglevel", "error", "-f", "lavfi",
                "-i", "sine=frequency=440:duration=5", "-c:a", "libopus", "-f", "webm", "pipe:1");
        var output = Path.of(args[0], "test.mp3");
        var encoder = pipeline.get(1).redirectOutput(output.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT);
        for (var process : ProcessBuilder.startPipeline(List.of(synthetic, encoder))) {
            if (process.waitFor() != 0) throw new IOException("FFmpeg pipeline failed");
        }
        if (Files.size(output) < 75000) throw new IOException("Truncated MP3");
        System.out.println("PASS: verified tools and transcoded synthetic WebM into " + Files.size(output) + " MP3 bytes");
        String testId = System.getenv("YOUTUBE_TEST_ID");
        if (testId != null) {
            var online = tools.pipeline(new YouTubeLink(testId, false));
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
}
