package gg.moonflower.etched.common.youtube;

import gg.moonflower.etched.common.youtube.YouTubeRelay.Chunk;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;
import static org.junit.jupiter.api.Assertions.*;

class YouTubeRelayTest {
    private static final String VIDEO = "aBcd1234-_5";
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final List<TestFeed> feeds = new ArrayList<>();
    private final List<Reply> received = new ArrayList<>();
    private final List<UUID> recipients = new ArrayList<>();
    private YouTubeSettings settings = YouTubeSettings.DEFAULT;
    private final YouTubeRelay relay = new YouTubeRelay(() -> settings, (video, options) -> {
        assertSame(settings, options);
        var feed = new TestFeed();
        feeds.add(feed);
        return feed;
    }, (player, reply) -> {
        received.add(reply);
        recipients.add(player);
    });

    @Test
    void appliesConfiguredLimitsAndDisableSwitchToNewRequests() {
        settings = new YouTubeSettings(false, 192, 48000, true, 30, 1, 2, 1, 0, 10, 5, 0, 0);
        relay.request(alice, new Request(1, VIDEO, false));
        assertEquals(DISABLED, received.getLast().status());
        assertTrue(feeds.isEmpty());
        settings = new YouTubeSettings(true, 192, 48000, true, 30, 1, 2, 1, 0, 10, 5, 0, 0);
        relay.request(alice, new Request(2, VIDEO, false));
        relay.request(alice, new Request(3, VIDEO, false));
        assertEquals(BUSY, received.get(1).status());
        relay.request(bob, new Request(4, "Abcdefghijk", false));
        assertEquals(BUSY, received.get(2).status());
        relay.request(bob, new Request(5, VIDEO, false));
        relay.request(UUID.randomUUID(), new Request(6, VIDEO, false));
        assertEquals(BUSY, received.get(3).status());
        assertEquals(1, feeds.size());
        for (int i = 0; i < 200; i++) relay.tick();
        assertEquals(1, feeds.getFirst().closes);
        relay.request(alice, new Request(7, VIDEO, false));
        relay.request(alice, new Request(7, "", true));
        relay.request(alice, new Request(8, VIDEO, false));
        assertEquals(3, feeds.size());
    }

    @Test
    void listenersShareOneFeedButReadIndependentlyAndReceiveCleanEof() {
        relay.request(alice, new Request(1, VIDEO, false));
        var feed = feeds.getFirst();
        feed.data.addAll(List.of(new Chunk(OK, new byte[]{1}), new Chunk(OK, new byte[]{2}), Chunk.end(OK)));
        relay.tick();
        relay.tick();
        assertEquals(1, received.size(), "do not push unsolicited chunks");
        relay.request(bob, new Request(1, VIDEO, false));
        relay.request(alice, new Request(1, "", false));
        relay.tick();
        assertEquals(1, feeds.size());
        for (int i = 1; i < 3; i++) {
            assertArrayEquals(new byte[]{(byte) (recipients.get(i).equals(alice) ? 2 : 1)}, received.get(i).audio());
        }
        relay.request(alice, new Request(1, "", false));
        relay.tick();
        assertEquals(OK, received.getLast().status());
        assertEquals(0, received.getLast().audio().length);
        assertEquals(0, feed.closes);
        relay.request(bob, new Request(1, "", false));
        relay.tick();
        assertArrayEquals(new byte[]{2}, received.getLast().audio());
        relay.request(bob, new Request(1, "", false));
        relay.tick();
        assertEquals(0, received.getLast().audio().length);
        assertEquals(1, feed.closes);
    }

    @Test
    void stopDisconnectAndShutdownOnlyReleaseTheLastOwner() {
        relay.request(alice, new Request(42, VIDEO, false));
        relay.request(bob, new Request(42, VIDEO, false));
        relay.request(alice, new Request(42, "", true));
        assertEquals(0, feeds.getFirst().closes);
        relay.disconnect(bob);
        assertEquals(1, feeds.getFirst().closes);
        relay.request(bob, new Request(44, VIDEO, false));
        relay.close();
        assertEquals(1, feeds.getLast().closes);
    }

    @Test
    void rejectsForgedRequestsAndLimitsProcessStarts() {
        relay.request(alice, new Request(1, "../abc01234", false));
        relay.request(alice, new Request(2, "", false));
        assertEquals(List.of(FAILED, FAILED), received.stream().map(Reply::status).toList());
        assertTrue(feeds.isEmpty());
        relay.request(alice, new Request(3, VIDEO, false));
        relay.request(alice, new Request(3, "", true));
        relay.request(alice, new Request(4, VIDEO, false));
        assertEquals(BUSY, received.getLast().status());
        assertEquals(1, feeds.size());
        for (int i = 0; i < 4; i++) {
            relay.request(UUID.randomUUID(), new Request(5, "aBcd1234-_" + i, false));
        }
        relay.request(bob, new Request(6, VIDEO, false));
        assertEquals(BUSY, received.getLast().status());
        assertEquals(5, feeds.size());
    }

    @Test
    void releasesHungWorkersEvenWhenDuplicateReadsArrive() {
        relay.request(alice, new Request(1, VIDEO, false));
        for (int i = 0; i < 900; i++) {
            relay.request(alice, new Request(1, "", false));
            relay.tick();
        }
        assertEquals(1, received.size());
        assertEquals(FAILED, received.getFirst().status());
        assertEquals(1, feeds.getFirst().closes);
    }

    @Test
    void slowListenersNeverReadOverwrittenData() {
        relay.request(alice, new Request(1, VIDEO, false));
        relay.request(bob, new Request(1, VIDEO, false));
        var feed = feeds.getFirst();
        for (int i = 0; i < 66; i++) {
            feed.data.add(new Chunk(OK, new byte[]{(byte) i}));
            relay.request(alice, new Request(1, "", false));
            relay.tick();
        }
        relay.request(bob, new Request(1, "", false));
        relay.tick();
        assertEquals(FAILED, received.getLast().status());
        assertEquals(bob, recipients.getLast());
        assertEquals(0, feed.closes);
        relay.request(bob, new Request(2, VIDEO, false));
        assertEquals(2, feeds.size(), "a late listener needs a new feed");
    }

    @Test
    void missingToolsAreReportedWithoutStartingAProcess() throws Exception {
        var feed = new YouTubeFeed(() -> { throw new IOException("Missing tool bundle"); });
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            Chunk chunk;
            while ((chunk = feed.poll()) == null && System.nanoTime() < deadline) Thread.sleep(10);
            assertNotNull(chunk);
            assertEquals(DISABLED, chunk.status());
        } finally {
            feed.close();
        }
    }

    @Test
    void codecsBoundBothDirections() {
        var buf = Unpooled.buffer();
        try {
            var request = new Request(42, VIDEO, false);
            Request.CODEC.encode(buf, request);
            assertEquals(request, Request.CODEC.decode(buf));
            var audio = new byte[CHUNK_SIZE];
            Reply.CODEC.encode(buf, new Reply(42, OK, audio));
            assertArrayEquals(audio, Reply.CODEC.decode(buf).audio());
            assertThrows(EncoderException.class, () -> Request.CODEC.encode(buf, new Request(1, VIDEO + "x", false)));
            buf.clear();
            assertThrows(EncoderException.class, () -> Reply.CODEC.encode(buf, new Reply(1, OK, new byte[CHUNK_SIZE + 1])));
        } finally {
            buf.release();
        }
    }

    private static final class TestFeed implements YouTubeRelay.Feed {
        final ArrayDeque<Chunk> data = new ArrayDeque<>();
        int closes;
        @Override public Chunk poll() { return data.poll(); }
        @Override public void close() { closes++; }
    }
}
