package gg.moonflower.etched.common.youtube;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class YouTubeMetadataTest {
    private final YouTubeLink video = new YouTubeLink("abC-_012345", true);

    @Test
    void storesTheMusicPageWithThePublicLabel() throws IOException {
        var track = YouTubeMetadata.parse(video,
                "{\"author_name\":\"Channel\",\"title\":\"Звук\"}".getBytes(StandardCharsets.UTF_8));
        assertEquals(video.page(), track.page());
        assertEquals("Channel", track.artist());
        assertEquals("Звук", track.title());
    }

    @Test
    void rejectsMalformedOrOversizedResponses() {
        for (String invalid : List.of("null", "[]", "{}", "<html>", "{\"title\":{},\"author_name\":\"a\"}")) {
            assertThrows(IOException.class, () -> YouTubeMetadata.parse(video, invalid.getBytes(StandardCharsets.UTF_8)));
        }
        assertThrows(IOException.class, () -> YouTubeMetadata.parse(video, new byte[16385]));
    }

    @Test
    void toolsOnlyReceiveTheCanonicalWatchUrlAndPipeInput() {
        var tools = YouTubeTools.in(Path.of("server with spaces"));
        var pipeline = tools.pipeline(video, YouTubeSettings.DEFAULT);
        var download = pipeline.getFirst().command();
        assertEquals(tools.downloader().toString(), download.getFirst());
        assertEquals("https://www.youtube.com/watch?v=abC-_012345", download.getLast());
        assertTrue(download.containsAll(List.of("--no-playlist", "--ignore-config", "--no-plugin-dirs")));
        var encoder = pipeline.getLast().command();
        assertEquals("pipe", encoder.get(encoder.indexOf("-protocol_whitelist") + 1));
        assertEquals("pipe:0", encoder.get(encoder.indexOf("-i") + 1));
        assertEquals("pipe:1", encoder.getLast());
    }

    @Test
    void onlineDiagnosticsOnlyEnableAdditionalReporting() {
        var tools = YouTubeTools.in(Path.of("tools"));
        var normal = tools.pipeline(video, YouTubeSettings.DEFAULT);
        var check = tools.pipeline(video, YouTubeSettings.DEFAULT, true);
        var args = new java.util.ArrayList<>(normal.getFirst().command());
        args.set(args.indexOf("--no-warnings"), "--verbose");
        assertEquals(args, check.getFirst().command());
        assertEquals(normal.getLast().command(), check.getLast().command());
        assertTrue(args.containsAll(List.of("--ignore-config", "--no-plugin-dirs", "--no-cache-dir")));
        assertTrue(args.stream().noneMatch(option -> option.contains("cookies")));
    }

    @Test
    void passesConfiguredQualityAndLimitsToTheTools() {
        var settings = new YouTubeSettings(true, 96, 48000, false, 25, 2, 10, 1, 5, 30, 7, 5, 120);
        var commands = YouTubeTools.in(Path.of("tools")).pipeline(video, settings);
        var fetch = commands.getFirst().command();
        var encode = commands.getLast().command();
        assertEquals("7", fetch.get(fetch.indexOf("--socket-timeout") + 1));
        assertEquals("!is_live & duration <= 1500", fetch.get(fetch.indexOf("--match-filters") + 1));
        assertEquals("96k", encode.get(encode.indexOf("-b:a") + 1));
        assertEquals("48000", encode.get(encode.indexOf("-ar") + 1));
        assertEquals("1", encode.get(encode.indexOf("-ac") + 1));
    }
}
