package gg.moonflower.etched.common.youtube;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.logging.LogUtils;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.JavaLayerException;
import javazoom.jl.decoder.SampleBuffer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;

/** Opt-in, one-shot diagnostics. No arbitrary URLs, account access or changes to playback routing. */
public final class YouTubeCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    // Public, 19-second speech clip "Me at the zoo". Only the first MP3 chunk is inspected.
    private static final YouTubeLink SAMPLE = new YouTubeLink("jNQXAC9IVRw", false);
    private final AtomicReference<Thread> active = new AtomicReference<>();
    private final boolean local;

    public YouTubeCheck(boolean local) {
        this.local = local;
    }

    public LiteralArgumentBuilder<CommandSourceStack> command(Supplier<YouTubeSettings> settings,
                                                              Function<CommandSourceStack, Executor> executor) {
        return Commands.literal("youtubecheck")
                .executes(ctx -> start(ctx.getSource(), settings.get(), executor.apply(ctx.getSource()), false))
                .then(Commands.literal("online")
                        .executes(ctx -> start(ctx.getSource(), settings.get(), executor.apply(ctx.getSource()), true)));
    }

    private int start(CommandSourceStack source, YouTubeSettings settings, Executor main, boolean online) {
        if (local && !YouTubeBundle.localClient()) {
            source.sendFailure(Component.literal("This client uses the server relay. Ask an operator to run /etched youtubecheck online."));
            return 0;
        }
        String label = local ? "YouTube local client" : "YouTube server";
        if (online && !settings.enabled()) {
            source.sendFailure(Component.literal(label + " playback is disabled. No request sent."));
            return 0;
        }
        var task = Thread.ofVirtual().name("Etched " + label + " check").unstarted(() -> {
            Thread self = Thread.currentThread();
            try {
                Result result = check(settings, online);
                main.execute(() -> {
                    if (!active.compareAndSet(self, null)) return;
                    String message = label + " check " + result.message();
                    if (result.passed()) {
                        LOGGER.info("{}", message);
                        source.sendSuccess(() -> Component.literal(message), false);
                    } else {
                        LOGGER.warn("{}", message);
                        source.sendFailure(Component.literal(message));
                    }
                });
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                active.compareAndSet(self, null);
            } catch (RuntimeException error) {
                active.compareAndSet(self, null);
                LOGGER.warn("{} check stopped ({})", label, error.getClass().getSimpleName());
            }
        });
        if (!active.compareAndSet(null, task)) {
            source.sendFailure(Component.literal(label + " check already in progress."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(label + " (" + (settings.enabled() ? settings.quality() : "disabled")
                + "). Checking " + (online ? "tools and anonymous audio from YouTube..." : "tools offline...")), false);
        task.start();
        return 1;
    }

    public void cancel() {
        var task = active.getAndSet(null);
        if (task != null) task.interrupt();
    }

    record Result(boolean passed, String message) {}

    private static Result check(YouTubeSettings settings, boolean online) throws InterruptedException {
        YouTubeTools tools;
        try {
            tools = YouTubeBundle.load(FMLPaths.GAMEDIR.get());
            tools.check();
        } catch (IOException | RuntimeException error) {
            LOGGER.warn("YouTube tools check failed ({})", error.getMessage());
            return new Result(false, "failed (TOOLS). Check the installed JAR, disk space and executable permissions.");
        }
        if (!online) return new Result(true, "passed offline. yt-dlp, Deno and FFmpeg work. YouTube access was not tested.");
        long pause = YouTubeFeed.remainingPause(settings);
        if (pause > 0) return new Result(false, "paused for " + pause + " more seconds. No request sent.");
        try (var feed = new YouTubeFeed(settings, () -> tools.pipeline(SAMPLE, settings, true))) {
            return inspect(feed, settings.timeoutSeconds(), TimeUnit.SECONDS);
        }
    }

    static Result inspect(YouTubeFeed feed, long timeout, TimeUnit unit) throws InterruptedException {
        var chunk = feed.awaitFirst(timeout, unit);
        if (chunk == null) return new Result(false, "timed out waiting for audio. Check outbound HTTPS and the stream timeout.");
        if (chunk.status() == OK && chunk.audio().length > 0) {
            if (decodes(chunk.audio()))
                return new Result(true, "passed online. Anonymous playback produced a decodable MP3 frame.");
            return new Result(false, "failed (DECODE). The returned audio could not be decoded.");
        }
        return new Result(false, switch (feed.denial()) {
            case BOT_CHECK -> "failed (BOT_CHECK). YouTube requested bot verification. No audio was available.";
            case RATE_LIMIT -> "failed (RATE_LIMIT). YouTube limited requests. Wait before retrying.";
            case SIGN_IN_REQUIRED -> "failed (SIGN_IN_REQUIRED). YouTube refused anonymous playback of the test video.";
            case FORBIDDEN -> "failed (HTTP 403). The media request was forbidden.";
            case NETWORK -> "failed (NETWORK). Check DNS, TLS and outbound HTTPS.";
            case PO_TOKEN -> "failed (PO_TOKEN). yt-dlp reported formats requiring Proof of Origin. No provider is bundled.";
            case NO_FORMAT -> "failed (NO_FORMAT). No matching HTTPS audio format was available.";
            case OTHER -> switch (chunk.status()) {
                case BUSY, SIGN_IN -> "skipped. A playback limit or cooldown is active.";
                case DISABLED -> "failed. The media tools could not start.";
                default -> "failed. No audio received. Check video availability and the media tool log.";
            };
        });
    }

    private static boolean decodes(byte[] mp3) {
        var bits = new Bitstream(new ByteArrayInputStream(mp3));
        try {
            var frame = bits.readFrame();
            return frame != null && new Decoder().decodeFrame(frame, bits) instanceof SampleBuffer samples
                    && samples.getBufferLength() > 0;
        } catch (JavaLayerException | RuntimeException invalid) {
            return false;
        }
    }
}
