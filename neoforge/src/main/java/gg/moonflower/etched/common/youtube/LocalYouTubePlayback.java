package gg.moonflower.etched.common.youtube;

import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;

/**
 * Client-thread playback for the optional native client. Requests and chunks stay in memory.
 * Sharing the scheduler gives local devices the same bounded buffers and cancellation as the server.
 */
public final class LocalYouTubePlayback {
    private static final UUID OWNER = new UUID(0, 0);
    private final YouTubeRelay scheduler;

    public LocalYouTubePlayback(Supplier<YouTubeSettings> settings, Consumer<Reply> audio) {
        this(settings, audio, YouTubeFeed::new);
    }

    LocalYouTubePlayback(Supplier<YouTubeSettings> settings, Consumer<Reply> audio,
                         BiFunction<YouTubeLink, YouTubeSettings, YouTubeRelay.Feed> start) {
        scheduler = new YouTubeRelay(settings, start, (owner, reply) -> audio.accept(reply));
    }

    public void request(Request request) {
        scheduler.request(OWNER, request);
    }

    public void tick() {
        scheduler.tick();
    }

    public void clear() {
        scheduler.close();
    }
}
