package gg.moonflower.etched.common.youtube;

import com.mojang.logging.LogUtils;
import gg.moonflower.etched.common.youtube.YouTubeRelay.Chunk;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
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
final class YouTubeFeed implements YouTubeRelay.Feed, AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final YouTubeAccess ACCESS = new YouTubeAccess(System::nanoTime);
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(0, YouTubeSettings.STREAM_LIMIT, 30, TimeUnit.SECONDS,
            new SynchronousQueue<>(), Thread.ofPlatform().daemon().name("Etched YouTube ", 0).factory());
    private final ArrayBlockingQueue<Chunk> chunks = new ArrayBlockingQueue<>(4);
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private Denial denial = Denial.OTHER;
    private Future<?> worker;

    YouTubeFeed(YouTubeLink video, YouTubeSettings settings) {
        this(settings, () -> {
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
        this(null, pipeline);
    }

    YouTubeFeed(YouTubeSettings settings, Pipeline pipeline) {
        try {
            worker = WORKERS.submit(() -> {
                try {
                    int status;
                    try {
                        var commands = pipeline.prepare();
                        status = settings == null ? OK : ACCESS.await(settings);
                        if (status == OK) status = transcode(commands, settings);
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

    private int transcode(List<ProcessBuilder> pipeline, YouTubeSettings settings) throws InterruptedException {
        List<Process> processes = List.of();
        try {
            if (closed.isDone()) return FAILED;
            processes = ProcessBuilder.startPipeline(pipeline);
            var running = processes;
            closed.thenRunAsync(() -> terminate(running));
            var access = checkAccess(processes.getFirst());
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
                    denial = access.completeOnTimeout(Denial.OTHER, 1, TimeUnit.SECONDS).join();
                    if (denial == Denial.BOT_CHECK || denial == Denial.RATE_LIMIT) {
                        int status = denial == Denial.BOT_CHECK ? SIGN_IN : BUSY;
                        if (settings != null) {
                            ACCESS.blocked(status);
                            LOGGER.warn("YouTube refused anonymous playback ({}). Pausing new downloads for {} seconds.",
                                    denial, settings.backoffSeconds());
                        }
                        return status;
                    }
                    if (denial == Denial.SIGN_IN_REQUIRED) {
                        LOGGER.warn("YouTube requires sign-in for this video");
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

    enum Denial { BOT_CHECK, RATE_LIMIT, SIGN_IN_REQUIRED, FORBIDDEN, NETWORK, PO_TOKEN, NO_FORMAT, OTHER }

    static Denial classify(String diagnostic) {
        if (diagnostic.contains("Sign in to confirm") && diagnostic.contains("not a bot")) return Denial.BOT_CHECK;
        if (diagnostic.contains("HTTP Error 429") || diagnostic.contains("rate-limited by YouTube")) return Denial.RATE_LIMIT;
        if (diagnostic.contains("Sign in to") || diagnostic.contains("playability status: LOGIN_REQUIRED"))
            return Denial.SIGN_IN_REQUIRED;
        if (diagnostic.contains("HTTP Error 403")) return Denial.FORBIDDEN;
        if (diagnostic.contains("timed out") || diagnostic.contains("Unable to resolve")
                || diagnostic.contains("Failed to resolve") || diagnostic.contains("Network is unreachable")
                || diagnostic.contains("CERTIFICATE_VERIFY_FAILED") || diagnostic.contains("Connection refused"))
            return Denial.NETWORK;
        if (diagnostic.contains("PO Token") && (diagnostic.contains("require a GVS PO Token")
                || diagnostic.contains("requires a PO Token") || diagnostic.contains("PO Token is required")))
            return Denial.PO_TOKEN;
        if (diagnostic.contains("Requested format is not available")) return Denial.NO_FORMAT;
        return Denial.OTHER;
    }

    // Keep only an overlapping window so a late error after verbose diagnostics is still recognized.
    static Denial readDenial(InputStream errors) throws IOException {
        byte[] buffer = new byte[8192];
        String overlap = "";
        Denial result = Denial.OTHER;
        int length;
        while ((length = errors.readNBytes(buffer, 0, buffer.length)) > 0) {
            String window = overlap + new String(buffer, 0, length, StandardCharsets.UTF_8);
            Denial found = classify(window);
            if (found.ordinal() < result.ordinal()) result = found;
            overlap = window.substring(Math.max(0, window.length() - 256));
        }
        return result;
    }

    // Drain stderr independently so the pipe cannot stall. Never log URLs or forward tool output.
    private static CompletableFuture<Denial> checkAccess(Process downloader) {
        var result = new CompletableFuture<Denial>();
        Thread.ofVirtual().name("Etched YouTube diagnostics").start(() -> {
            try (var error = downloader.getErrorStream()) {
                result.complete(readDenial(error));
            } catch (IOException ignored) {
                result.complete(Denial.OTHER);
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

    Chunk awaitFirst(long timeout, TimeUnit unit) throws InterruptedException {
        return chunks.poll(timeout, unit);
    }

    // The terminal chunk publishes the worker's failure to the reader through the queue.
    Denial denial() { return denial; }

    static long remainingPause(YouTubeSettings settings) { return ACCESS.remainingSeconds(settings); }

    @Override public void close() {
        if (closed.complete(null) && worker != null) worker.cancel(true);
    }
}
