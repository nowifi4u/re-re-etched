package gg.moonflower.etched.client.radio.source;

import com.mojang.logging.LogUtils;
import gg.moonflower.etched.client.radio.RadioCancellation;
import gg.moonflower.etched.client.radio.RadioFailure;
import gg.moonflower.etched.common.youtube.LocalYouTubePlayback;
import gg.moonflower.etched.common.youtube.YouTubeBundle;
import gg.moonflower.etched.neoforge.Etched;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;

/** Only the existing background audio producer waits for replies. Packet handlers never block. */
public final class YouTubeInputStream extends InputStream {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private static final AtomicInteger NEXT = new AtomicInteger();
    private static final ConcurrentHashMap<Integer, YouTubeInputStream> ACTIVE = new ConcurrentHashMap<>();
    private static final LocalYouTubePlayback LOCAL = YouTubeBundle.localClient()
            ? new LocalYouTubePlayback(() -> Etched.CLIENT_YOUTUBE.settings(), YouTubeInputStream::deliver)
            : null;

    private final int stream = NEXT.incrementAndGet();
    private final ArrayBlockingQueue<Reply> replies = new ArrayBlockingQueue<>(1);
    private final Consumer<Request> send;
    private String videoId;
    private byte[] audio = new byte[0];
    private int position;
    private boolean eof;

    static YouTubeInputStream open(String id, RadioCancellation cancellation) throws RadioSourceException {
        var config = Etched.CLIENT_YOUTUBE;
        if (!config.enabled()) throw failure(RadioFailure.Code.YOUTUBE_DISABLED);
        if (config.logPlayback()) LOGGER.info("Opening YouTube audio via {}", config.summary());
        var game = Minecraft.getInstance();
        if (LOCAL != null) {
            return new YouTubeInputStream(id, cancellation, request -> game.execute(() -> {
                if (request.stop() || ACTIVE.containsKey(request.stream())) LOCAL.request(request);
            }));
        }
        var connection = game.getConnection();
        if (connection == null) throw failure(RadioFailure.Code.YOUTUBE_FAILED);
        return new YouTubeInputStream(id, cancellation, request -> game.execute(() -> {
            if (game.getConnection() != connection) return;
            if (request.stop() || ACTIVE.containsKey(request.stream())) connection.send(request);
        }));
    }

    YouTubeInputStream(String id, RadioCancellation cancellation, Consumer<Request> send) {
        this.videoId = id;
        this.send = send;
        ACTIVE.put(stream, this);
        cancellation.onCancel(this::close);
    }

    public static void receive(Reply reply) {
        // Ignore unsolicited server chunks on clients that opted into local playback.
        if (LOCAL == null) deliver(reply);
    }

    private static void deliver(Reply reply) {
        var input = ACTIVE.get(reply.stream());
        if (input != null) input.replies.offer(reply);
    }

    public static void tickLocal() {
        if (LOCAL != null) LOCAL.tick();
    }

    public static void clear() {
        ACTIVE.values().forEach(YouTubeInputStream::close);
        if (LOCAL != null) LOCAL.clear();
    }

    @Override public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) == -1 ? -1 : Byte.toUnsignedInt(one[0]);
    }

    @Override public int read(byte[] bytes, int offset, int length) throws IOException {
        Objects.checkFromIndexSize(offset, length, bytes.length);
        if (length == 0) return 0;
        if (eof) return -1;
        if (!ACTIVE.containsKey(stream)) throw new InterruptedIOException("YouTube stream closed");
        if (position == audio.length) {
            send.accept(new Request(stream, videoId, false));
            videoId = "";
            Reply reply;
            try {
                reply = replies.poll(60, TimeUnit.SECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("YouTube playback interrupted");
            }
            if (!ACTIVE.containsKey(stream)) throw new InterruptedIOException("YouTube stream closed");
            if (reply == null) throw failure(RadioFailure.Code.READ_TIMEOUT);
            if (reply.status() != OK) throw failure(switch (reply.status()) {
                case DISABLED -> RadioFailure.Code.YOUTUBE_DISABLED;
                case SIGN_IN -> RadioFailure.Code.YOUTUBE_SIGN_IN;
                case BUSY -> RadioFailure.Code.RESOURCE_LIMIT;
                default -> RadioFailure.Code.YOUTUBE_FAILED;
            });
            audio = reply.audio();
            position = 0;
            if (audio.length == 0) {
                eof = true;
                ACTIVE.remove(stream, this);
                return -1;
            }
        }
        int count = Math.min(length, audio.length - position);
        System.arraycopy(audio, position, bytes, offset, count);
        position += count;
        return count;
    }

    @Override public void close() {
        if (ACTIVE.remove(stream, this)) {
            replies.offer(new Reply(stream, FAILED, new byte[0]));
            send.accept(new Request(stream, "", true));
        }
    }

    private static RadioSourceException failure(RadioFailure.Code code) {
        LOGGER.warn("YouTube playback on client failed ({}, {})", LOCAL == null ? "server relay" : "local", code);
        return new RadioSourceException(code, false, "YouTube playback unavailable", null);
    }
}
