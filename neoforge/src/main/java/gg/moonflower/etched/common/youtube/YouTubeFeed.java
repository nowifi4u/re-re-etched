package gg.moonflower.etched.common.youtube;

import com.mojang.logging.LogUtils;
import gg.moonflower.etched.common.youtube.YouTubeRelay.Chunk;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;

/** Server-only, bounded pipe from yt-dlp to FFmpeg. Never wait for a process on the game thread. */
final class YouTubeFeed implements YouTubeRelay.Feed {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(0, 4, 30, TimeUnit.SECONDS,
            new SynchronousQueue<>(), Thread.ofPlatform().daemon().name("Etched YouTube ", 0).factory());
    private final ArrayBlockingQueue<Chunk> chunks = new ArrayBlockingQueue<>(4);
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private Future<?> worker;

    YouTubeFeed(YouTubeLink video) {
        this(YouTubeTools.server(), video);
    }

    YouTubeFeed(YouTubeTools tools, YouTubeLink video) {
        try {
            worker = WORKERS.submit(() -> {
                try {
                    int status = transcode(tools, video);
                    if (!closed.isDone()) chunks.put(Chunk.end(status));
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            });
        } catch (RejectedExecutionException busy) {
            chunks.add(Chunk.end(BUSY));
        }
    }

    private int transcode(YouTubeTools tools, YouTubeLink video) throws InterruptedException {
        if (!tools.installed()) return DISABLED;
        List<Process> processes = List.of();
        try {
            if (closed.isDone()) return FAILED;
            processes = ProcessBuilder.startPipeline(tools.pipeline(video));
            var running = processes;
            closed.thenRunAsync(() -> terminate(running));
            processes.getFirst().getOutputStream().close();
            boolean received = false;
            try (var audio = processes.getLast().getInputStream()) {
                while (!closed.isDone()) {
                    byte[] data = audio.readNBytes(CHUNK_SIZE);
                    if (data.length == 0) break;
                    received = true;
                    chunks.put(new Chunk(OK, data));
                }
            }
            if (closed.isDone()) return FAILED;
            for (Process process : processes) {
                if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) {
                    LOGGER.warn("YouTube playback failed in {}. Check the server tools and video availability.",
                            process == processes.getFirst() ? "yt-dlp" : "FFmpeg");
                    return FAILED;
                }
            }
            return received ? OK : FAILED;
        } catch (IOException | RuntimeException failure) {
            if (!closed.isDone()) LOGGER.warn("YouTube media pipeline failed ({})", failure.getClass().getSimpleName());
            return FAILED;
        } finally {
            terminate(processes);
        }
    }

    private static void terminate(List<Process> processes) {
        for (var process : processes) {
            if (process.isAlive()) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.toHandle().destroyForcibly();
            }
        }
    }

    @Override public Chunk poll() { return chunks.poll(); }

    @Override public void close() {
        if (closed.complete(null) && worker != null) worker.cancel(true);
    }
}
