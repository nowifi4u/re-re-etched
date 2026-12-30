package gg.moonflower.etched.common.youtube;

import gg.moonflower.etched.client.radio.RadioFailure;
import gg.moonflower.etched.client.radio.source.RadioSourceException;
import gg.moonflower.etched.client.radio.source.YouTubeInputStream;
import gg.moonflower.etched.client.radio.source.YouTubePlaybackTest;
import gg.moonflower.etched.client.radio.stream.RadioMp3AudioStream;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;
import static org.junit.jupiter.api.Assertions.*;

/** Exercise the production worker, pipe, relay, wire codecs, client stream and decoder without network access. */
class YouTubePipelineTest {
    @TempDir Path directory;
    private final UUID player = UUID.randomUUID();
    private boolean answered;

    @Test
    void streamsSyntheticAudioThroughBothProcessesAndTheWire() throws Exception {
        try (var stream = open("audio"); var decoder = new RadioMp3AudioStream(stream)) {
            int pcm = 0;
            int n;
            while ((n = decoder.read(8192).remaining()) > 0) pcm += n;
            assertTrue(pcm >= 4 * 44100 * 4);
            assertEquals(-1, stream.read());
        }
    }

    @Test
    void reportsSignInWithoutForwardingDiagnostics() throws Exception {
        try (var stream = open("blocked")) {
            var failure = assertThrows(RadioSourceException.class, stream::read);
            assertEquals(RadioFailure.Code.YOUTUBE_SIGN_IN, failure.code());
            assertFalse(failure.getMessage().contains("secret"));
        }
    }

    @Test
    void aCorruptBundleCannotReplaceAnInstalledTool() throws IOException {
        var tool = Files.writeString(directory.resolve("tool"), "previous");
        assertThrows(IOException.class, () -> YouTubeBundle.install(
                new ByteArrayInputStream(new byte[]{1, 2}), tool, "invalid"));
        assertEquals("previous", Files.readString(tool));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
    }

    private YouTubeInputStream open(String mode) throws IOException {
        var source = Files.writeString(directory.resolve("Fixture.java"), """
                import java.nio.file.*;
                class Fixture {
                    public static void main(String[] args) throws Exception {
                        switch (args[0]) {
                            case "audio" -> Files.copy(Path.of(args[1]), System.out);
                            case "pipe" -> System.in.transferTo(System.out);
                            case "blocked" -> {
                                System.err.println("ERROR: Sign in to confirm. secret");
                                System.exit(1);
                            }
                        }
                    }
                }
                """);
        var fixture = directory.resolve("test.mp3");
        String music = System.getenv("ETCHED_TEST_MP3");
        try (var audio = music == null ? getClass().getResourceAsStream("/gg/moonflower/etched/client/radio/audio/stereo-long.mp3")
                : Files.newInputStream(Path.of(music))) {
            assertNotNull(audio);
            Files.copy(audio, fixture);
        }
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var relay = new YouTubeRelay(() -> YouTubeSettings.DEFAULT, (video, options) -> new YouTubeFeed(() -> List.of(
                new ProcessBuilder(java, source.toString(), mode, fixture.toString()),
                new ProcessBuilder(java, source.toString(), "pipe").redirectError(ProcessBuilder.Redirect.INHERIT))),
                (id, reply) -> {
                    assertEquals(player, id);
                    var wire = Unpooled.buffer();
                    try {
                        Reply.CODEC.encode(wire, reply);
                        YouTubeInputStream.receive(Reply.CODEC.decode(wire));
                        answered = true;
                    } finally {
                        wire.release();
                    }
                });
        return YouTubePlaybackTest.loopback(request -> {
            answered = false;
            var wire = Unpooled.buffer();
            try {
                Request.CODEC.encode(wire, request);
                relay.request(player, Request.CODEC.decode(wire));
            } finally {
                wire.release();
            }
            if (request.stop()) return;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (!answered) {
                relay.tick();
                if (System.nanoTime() > deadline) {
                    relay.close();
                    fail("No server reply");
                }
                if (!answered) LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(50));
            }
        });
    }
}
