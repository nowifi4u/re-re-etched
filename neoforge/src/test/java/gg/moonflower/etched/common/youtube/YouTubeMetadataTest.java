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
        var pipeline = tools.pipeline(video);
        var download = pipeline.getFirst().command();
        assertEquals(tools.downloader().toString(), download.getFirst());
        assertEquals("https://www.youtube.com/watch?v=abC-_012345", download.getLast());
        assertTrue(download.containsAll(List.of("--no-playlist", "--ignore-config", "--no-plugin-dirs")));
        var encoder = pipeline.getLast().command();
        assertEquals("pipe", encoder.get(encoder.indexOf("-protocol_whitelist") + 1));
        assertEquals("pipe:0", encoder.get(encoder.indexOf("-i") + 1));
        assertEquals("pipe:1", encoder.getLast());
    }
}
