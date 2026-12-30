package gg.moonflower.etched.common.youtube;

import gg.moonflower.etched.client.radio.RadioFailure;
import gg.moonflower.etched.client.radio.source.RadioSourceException;
import gg.moonflower.etched.client.radio.source.YouTubeInputStream;
import gg.moonflower.etched.client.radio.source.YouTubePlaybackTest;
import gg.moonflower.etched.common.youtube.YouTubeRelay.Chunk;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;
import static org.junit.jupiter.api.Assertions.*;

class LocalYouTubePlaybackTest {
    @Test
    void selectsNativeBundleByJvmPlatform() throws IOException {
        assertEquals("windows-x64", YouTubeBundle.platform("Windows 11", "amd64"));
        assertEquals("windows-x64", YouTubeBundle.platform("Windows 10", "x86_64"));
        assertEquals("macos-x64", YouTubeBundle.platform("Mac OS X", "x86_64"));
        assertEquals("macos-arm64", YouTubeBundle.platform("Mac OS X", "aarch64"));
        assertEquals("linux-x64", YouTubeBundle.platform("Linux", "amd64"));
        assertEquals("linux-arm64", YouTubeBundle.platform("Linux", "arm64"));
        assertThrows(IOException.class, () -> YouTubeBundle.platform("Windows 11", "aarch64"));
        assertThrows(IOException.class, () -> YouTubeBundle.platform("Linux", "x86"));
        assertThrows(IOException.class, () -> YouTubeBundle.platform("Other", "amd64"));
    }

    @Test
    void twoLocalDevicesShareAudioAndReleaseTheWorkerAfterTheLastDeviceStops() throws Exception {
        var starts = new AtomicInteger();
        var stops = new AtomicInteger();
        byte[] audio = {1, 2, 3};
        var playback = new LocalYouTubePlayback(() -> YouTubeSettings.DEFAULT, YouTubeInputStream::receive,
                (video, settings) -> {
                    starts.incrementAndGet();
                    return new YouTubeRelay.Feed() {
                        boolean played;
                        public Chunk poll() {
                            if (played) return Chunk.end(OK);
                            played = true;
                            return new Chunk(OK, audio);
                        }
                        public void close() { stops.incrementAndGet(); }
                    };
                });
        Consumer<Request> local = request -> {
            playback.request(request);
            playback.tick();
        };
        try (var first = YouTubePlaybackTest.loopback(local); var second = YouTubePlaybackTest.loopback(local)) {
            assertEquals(1, first.read());
            assertEquals(1, second.read());
            assertEquals(1, starts.get());
            first.close();
            assertEquals(0, stops.get());
            assertArrayEquals(new byte[]{2, 3}, second.readAllBytes());
            assertEquals(1, stops.get());
        }
        playback.clear();
        assertEquals(1, stops.get());
    }

    @Test
    void disabledPlaybackNeverStartsTools() throws IOException {
        var disabled = new YouTubeSettings(false, 128, 44100, true, 30, 2, 16, 16, 0, 10, 5, 5, 120);
        var playback = new LocalYouTubePlayback(() -> disabled, YouTubeInputStream::receive,
                (video, settings) -> fail("Disabled playback started a worker"));
        try (var input = YouTubePlaybackTest.loopback(playback::request)) {
            assertEquals(RadioFailure.Code.YOUTUBE_DISABLED, assertThrows(RadioSourceException.class, input::read).code());
        }
    }
}
