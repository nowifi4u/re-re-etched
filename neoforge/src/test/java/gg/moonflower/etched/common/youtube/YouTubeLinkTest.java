package gg.moonflower.etched.common.youtube;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class YouTubeLinkTest {
    private static final String ID = "-aB_0123456";

    @Test
    void extractsOneVideoAndDropsAllExtras() {
        for (String link : List.of("https://www.youtube.com/watch?list=foo&v=" + ID + "&t=9",
                "http://YOUTU.BE/" + ID + "?si=secret", "https://youtube.com/shorts/" + ID + "/",
                "https://m.youtube.com/watch?v=" + ID + "#t=1", "https://youtube.com/embed/" + ID,
                "https://www.youtube.com/live/" + ID)) {
            var video = YouTubeLink.parse(URI.create(link)).orElseThrow();
            assertEquals(ID, video.id());
            assertEquals("https://www.youtube.com/watch?v=" + ID, video.page().toString());
        }
        var music = YouTubeLink.parse(URI.create("https://music.YouTube.com/watch?v=" + ID + "&list=RDabc")).orElseThrow();
        assertTrue(music.music());
        assertEquals("https://music.youtube.com/watch?v=" + ID, music.page().toString());
    }

    @Test
    void rejectsOtherHostsAmbiguousInputsAndNonVideoLinks() {
        for (String link : List.of("https://youtube.com.example.org/watch?v=" + ID,
                "https://youtube.com@elsewhere.org/watch?v=" + ID, "https://user@youtu.be/" + ID,
                "file://youtube.com/watch?v=" + ID, "https://youtube.com:8080/watch?v=" + ID,
                "https://youtube.com/playlist?list=" + ID, "https://youtu.be/" + ID + "/extra",
                "https://www.youtube.com/watch?v=" + ID + "&v=" + ID, "https://youtu.be/tooShort",
                "https://youtu.be/" + ID + "%20", "https://youtube.com/watch?v=../etc/test")) {
            assertTrue(YouTubeLink.parse(URI.create(link)).isEmpty(), link);
        }
        assertThrows(IllegalArgumentException.class, () -> new YouTubeLink("https://bad", false));
    }
}
