package gg.moonflower.etched.client.radio.source;

import gg.moonflower.etched.client.radio.RadioCancellation;
import gg.moonflower.etched.client.radio.RadioFailure;
import gg.moonflower.etched.client.radio.stream.RadioMp3AudioStream;
import org.junit.jupiter.api.Test;

import java.io.InterruptedIOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;
import static org.junit.jupiter.api.Assertions.*;

public class YouTubePlaybackTest {
    private static final String ID = "A0_B1-C2d3e";

    public static YouTubeInputStream loopback(java.util.function.Consumer<Request> send) {
        return new YouTubeInputStream(ID, new RadioCancellation(), send);
    }

    @Test
    void productionResolversHandleVideosBeforeDirectHttpOnBothDevices() throws Exception {
        var context = new RadioResolveContext((request, cancel) -> {
            throw new AssertionError("Video playback must not contact YouTube from the client");
        }, uri -> {}, new RadioCancellation(), RadioResolveLimits.DEFAULT);
        for (boolean disc : List.of(true, false)) {
            var resolver = RadioResolveContext.createResolver(disc);
            var input = URI.create("https://music.youtube.com/watch?list=X&v=" + ID);
            var program = resolver.resolveProgram(input, context);
            assertEquals(RadioSourceProgram.Kind.SERVICE_TRACKS, program.kind());
            assertEquals(1, program.tracks().size());
            assertEquals("https://music.youtube.com/watch?v=" + ID, program.tracks().getFirst().source().toString());
            assertThrows(RadioSourceException.class, () ->
                    resolver.resolveProgram(URI.create("https://youtube.com/playlist?list=X"), context));
            assertEquals(RadioSourceProgram.Kind.STATION,
                    resolver.resolveProgram(URI.create("https://example.org/station.mp3"), context).kind());
        }
    }

    @Test
    void syntheticMp3SurvivesChunkedDeliveryAndDecodesToPcm() throws Exception {
        byte[] mp3;
        try (var fixture = getClass().getResourceAsStream("/gg/moonflower/etched/client/radio/audio/stereo-long.mp3")) {
            assertNotNull(fixture);
            mp3 = fixture.readAllBytes();
        }
        List<Request> sent = new ArrayList<>();
        try (var input = new YouTubeInputStream(ID, new RadioCancellation(), request -> {
            if (request.stop()) fail("A completed stream does not need cancellation");
            int offset = Math.min(mp3.length, sent.size() * CHUNK_SIZE);
            sent.add(request);
            YouTubeInputStream.receive(new Reply(request.stream(), OK,
                    Arrays.copyOfRange(mp3, offset, Math.min(mp3.length, offset + CHUNK_SIZE))));
        }); var decoder = new RadioMp3AudioStream(input)) {
            int pcm = 0;
            int read;
            while ((read = decoder.read(8192).remaining()) > 0) pcm += read;
            assertTrue(pcm > 44100 * 4);
            assertTrue(sent.size() > 2);
            assertEquals(ID, sent.getFirst().videoId());
            assertTrue(sent.stream().skip(1).allMatch(request -> request.videoId().isEmpty()));
            assertEquals(-1, input.read());
        }
    }

    @Test
    void cancellationInterruptsWaitingReadsAndStopsOnlyOnce() throws Exception {
        var cancel = new RadioCancellation();
        var opened = new CountDownLatch(1);
        var stopped = new ArrayList<Request>();
        try (var input = new YouTubeInputStream(ID, cancel, request -> {
            if (request.stop()) stopped.add(request);
            else opened.countDown();
        })) {
            var read = CompletableFuture.runAsync(() -> assertThrows(InterruptedIOException.class, input::read));
            assertTrue(opened.await(5, TimeUnit.SECONDS));
            cancel.cancel();
            read.get(5, TimeUnit.SECONDS);
        }
        assertEquals(1, stopped.size());
    }

    @Test
    void unavailableToolsAreFatalInsteadOfTriggeringAnEndlessReconnect() throws Exception {
        try (var input = new YouTubeInputStream(ID, new RadioCancellation(), request ->
                YouTubeInputStream.receive(new Reply(request.stream(), DISABLED, new byte[0])))) {
            var failure = assertThrows(RadioSourceException.class, input::read);
            assertFalse(failure.recoverable());
            assertEquals(RadioFailure.Code.YOUTUBE_DISABLED, failure.code());
        }
    }
}
