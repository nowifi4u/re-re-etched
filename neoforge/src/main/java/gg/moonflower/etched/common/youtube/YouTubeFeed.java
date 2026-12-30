package gg.moonflower.etched.common.youtube;

import com.mojang.logging.LogUtils;
import gg.moonflower.etched.common.youtube.YouTubeRelay.Chunk;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;

/** Bounded pipe from yt-dlp to FFmpeg. Never wait for a process on the game thread. */
final class YouTubeFeed implements YouTubeRelay.Feed {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(0, YouTubeSettings.STREAM_LIMIT, 30, TimeUnit.SECONDS,
            new SynchronousQueue<>(), Thread.ofPlatform().daemon().name("Etched YouTube ", 0).factory());
    private final ArrayBlockingQueue<Chunk> chunks = new ArrayBlockingQueue<>(4);
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private Future<?> worker;

    YouTubeFeed(YouTubeLink video, YouTubeSettings settings) {
        this(() -> {
            var tools = YouTubeBundle.load(FMLPaths.GAMEDIR.get());
            if (!tools.installed()) throw new IOException("Missing executable media tools");
            return tools.pipeline(video, settings);
        });
    }

    @FunctionalInterface
    interface Pipeline {
        List<ProcessBuilder> prepare() throws IOException;
    }

    YouTubeFeed(Pipeline pipeline) {
        try {
            worker = WORKERS.submit(() -> {
                try {
                    int status;
                    try {
                        status = transcode(pipeline.prepare());
                    } catch (IOException | RuntimeException error) {
                        LOGGER.warn("Could not prepare the bundled YouTube tools: {}", error.getMessage());
                        status = DISABLED;
                    }
                    if (!closed.isDone()) chunks.put(Chunk.end(status));
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            });
        } catch (RejectedExecutionException busy) {
            chunks.add(Chunk.end(BUSY));
        }
    }

    private int transcode(List<ProcessBuilder> pipeline) throws InterruptedException {
        List<Process> processes = List.of();
        try {
            if (closed.isDone()) return FAILED;
            processes = ProcessBuilder.startPipeline(pipeline);
            var running = processes;
            closed.thenRunAsync(() -> terminate(running));
            var signIn = checkAccess(processes.getFirst());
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
                    if (signIn.completeOnTimeout(false, 1, TimeUnit.SECONDS).join()) {
                        LOGGER.warn("YouTube blocked anonymous playback for this request");
                        return SIGN_IN;
                    }
                    LOGGER.warn("YouTube playback failed in {}. Check the bundled tools and video availability.",
                            process == processes.getFirst() ? "yt-dlp" : "FFmpeg");
                    return FAILED;
                }
            }
            if (!received) LOGGER.warn("YouTube returned no audio. Check the duration limit and video availability.");
            return received ? OK : FAILED;
        } catch (IOException | RuntimeException failure) {
            if (!closed.isDone()) LOGGER.warn("Could not run bundled YouTube tools. Check host permissions and disk space ({})",
                    failure.getClass().getSimpleName());
            return FAILED;
        } finally {
            terminate(processes);
        }
    }

    // Drain stderr independently so the pipe cannot stall. Never log URLs or forward tool output.
    private static CompletableFuture<Boolean> checkAccess(Process downloader) {
        var result = new CompletableFuture<Boolean>();
        Thread.ofVirtual().name("Etched YouTube diagnostics").start(() -> {
            try (var error = downloader.getErrorStream()) {
                var prefix = new String(error.readNBytes(8192), StandardCharsets.UTF_8);
                result.complete(prefix.contains("Sign in to"));
                error.transferTo(OutputStream.nullOutputStream());
            } catch (IOException ignored) {
                result.complete(false);
            }
        });
        return result;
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
