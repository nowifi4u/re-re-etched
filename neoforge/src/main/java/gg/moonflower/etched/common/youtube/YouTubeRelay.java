package gg.moonflower.etched.common.youtube;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;

/** Owned by the server or local client tick thread. Listeners share a transcode and pull at their own pace. */
final class YouTubeRelay {
    private static final int WINDOW = 64; // 1 MiB per active feed

    interface Feed {
        /** Nonblocking. Null means the worker is still preparing audio. */
        Chunk poll();
        void close();
    }

    record Chunk(int status, byte[] audio) {
        static Chunk end(int status) { return new Chunk(status, new byte[0]); }
    }

    private record Key(UUID player, int stream) {}

    private final Map<Key, Listener> listeners = new HashMap<>();
    private final Map<UUID, Integer> lastStart = new HashMap<>();
    private final Supplier<YouTubeSettings> settings;
    private final BiFunction<YouTubeLink, YouTubeSettings, Feed> start;
    private final BiConsumer<UUID, Reply> send;
    private int tick;

    YouTubeRelay(Supplier<YouTubeSettings> settings, BiFunction<YouTubeLink, YouTubeSettings, Feed> start,
                 BiConsumer<UUID, Reply> send) {
        this.settings = settings;
        this.start = start;
        this.send = send;
    }

    void request(UUID player, Request request) {
        var key = new Key(player, request.stream());
        var listener = listeners.get(key);
        if (request.stop()) {
            remove(key);
            return;
        }
        if (request.videoId().isEmpty()) {
            if (listener == null) reject(key, FAILED);
            else listener.waiting = true;
            return;
        }
        if (listener != null || !YouTubeLink.validId(request.videoId())) {
            reject(key, FAILED);
            return;
        }
        var limits = settings.get();
        if (!limits.enabled()) {
            reject(key, DISABLED);
            return;
        }
        if (listeners.size() >= limits.maxListeners() ||
                listeners.keySet().stream().filter(k -> k.player.equals(player)).count() >= limits.maxPerPlayer()) {
            reject(key, BUSY);
            return;
        }

        // Join only if the beginning is still buffered. New listeners always hear the whole track.
        Track track = listeners.values().stream().map(l -> l.track)
                .filter(t -> t.id.equals(request.videoId()) && t.produced <= WINDOW).findFirst().orElse(null);
        if (track == null) {
            if (listeners.values().stream().map(l -> l.track).distinct().count() >= limits.maxStreams()
                    || lastStart.containsKey(player) && tick - lastStart.get(player) < limits.cooldownSeconds() * 20) {
                reject(key, BUSY);
                return;
            }
            lastStart.put(player, tick);
            track = new Track(request.videoId(), start.apply(new YouTubeLink(request.videoId(), false), limits));
        }
        track.listeners++;
        listeners.put(key, new Listener(track, tick, limits.timeoutSeconds() * 20));
    }

    void tick() {
        tick++;
        if (listeners.isEmpty()) return;
        var iterator = listeners.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var listener = entry.getValue();
            Chunk chunk;
            if (tick - listener.lastProgress >= listener.timeoutTicks) {
                com.mojang.logging.LogUtils.getLogger().warn("YouTube stream timed out after {} ticks", listener.timeoutTicks);
                chunk = Chunk.end(FAILED);
            } else {
                if (!listener.waiting) continue;
                chunk = listener.track.next(listener.cursor);
                if (chunk == null) continue;
            }
            Key key = entry.getKey();
            send.accept(key.player, new Reply(key.stream, chunk.status, chunk.audio));
            if (chunk.audio.length == 0) {
                iterator.remove();
                listener.release();
            } else {
                listener.cursor++;
                listener.waiting = false;
                listener.lastProgress = tick;
            }
        }
    }

    void disconnect(UUID player) {
        listeners.entrySet().removeIf(entry -> {
            if (!entry.getKey().player.equals(player)) return false;
            entry.getValue().release();
            return true;
        });
        lastStart.remove(player);
    }

    void close() {
        listeners.values().forEach(Listener::release);
        listeners.clear();
        lastStart.clear();
    }

    private void reject(Key key, int status) {
        send.accept(key.player, new Reply(key.stream, status, new byte[0]));
    }

    private void remove(Key key) {
        Listener listener = listeners.remove(key);
        if (listener != null) listener.release();
    }

    private static final class Listener {
        final Track track;
        final int timeoutTicks;
        int cursor;
        int lastProgress;
        boolean waiting = true;

        Listener(Track track, int tick, int timeoutTicks) {
            this.track = track;
            this.timeoutTicks = timeoutTicks;
            this.lastProgress = tick;
        }

        void release() {
            if (--track.listeners == 0) track.feed.close();
        }
    }

    private static final class Track {
        final String id;
        final Feed feed;
        final Chunk[] window = new Chunk[WINDOW];
        int produced;
        int listeners;

        Track(String id, Feed feed) {
            this.id = id;
            this.feed = feed;
        }

        Chunk next(int cursor) {
            if (cursor < produced - WINDOW) return Chunk.end(FAILED);
            if (cursor == produced) {
                Chunk chunk = feed.poll();
                if (chunk == null) return null;
                window[produced++ % WINDOW] = chunk;
            }
            return window[cursor % WINDOW];
        }
    }
}
