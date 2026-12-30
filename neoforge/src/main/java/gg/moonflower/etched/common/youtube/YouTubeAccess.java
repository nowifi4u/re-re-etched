package gg.moonflower.etched.common.youtube;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;

/** Pace new downloads across all devices in this JVM. Existing listeners keep receiving audio. */
final class YouTubeAccess {
    private final LongSupplier clock;
    private long lastStart;
    private long blockedAt;
    private boolean started;
    private int blockedStatus = OK;

    YouTubeAccess(LongSupplier clock) {
        this.clock = clock;
    }

    /** Called only by cancellable media workers. Never queue beyond the stream timeout. */
    int await(YouTubeSettings settings) throws InterruptedException {
        long delay;
        while ((delay = tryStart(settings)) > 0) {
            if (delay >= TimeUnit.SECONDS.toNanos(settings.timeoutSeconds())) return BUSY;
            TimeUnit.NANOSECONDS.sleep(delay);
        }
        return (int) -delay;
    }

    /** Zero grants a slot, positive values are nanoseconds to wait, negatives are terminal statuses. */
    synchronized long tryStart(YouTubeSettings settings) {
        long now = clock.getAsLong();
        if (blockedStatus != OK && now - blockedAt < TimeUnit.SECONDS.toNanos(settings.backoffSeconds()))
            return -blockedStatus;
        blockedStatus = OK;
        long remaining = TimeUnit.SECONDS.toNanos(settings.startIntervalSeconds()) - (now - lastStart);
        if (started && remaining > 0) return remaining;
        lastStart = now;
        started = true;
        return 0;
    }

    synchronized void blocked(int status) {
        blockedAt = clock.getAsLong();
        blockedStatus = status;
    }

    synchronized long remainingSeconds(YouTubeSettings settings) {
        if (blockedStatus == OK) return 0;
        long elapsed = TimeUnit.NANOSECONDS.toSeconds(clock.getAsLong() - blockedAt);
        return Math.max(0, settings.backoffSeconds() - elapsed);
    }
}
