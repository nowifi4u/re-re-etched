package gg.moonflower.etched.common.youtube;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

import static gg.moonflower.etched.common.youtube.YouTubePackets.*;
import static org.junit.jupiter.api.Assertions.*;

class YouTubeAccessTest {
    @Test
    void spacesNewDownloadsAndStopsRequestsDuringConnectionWideChallenges() throws InterruptedException {
        var clock = new AtomicLong();
        var access = new YouTubeAccess(clock::get);
        var settings = YouTubeSettings.DEFAULT;
        assertEquals(OK, access.await(settings));
        clock.addAndGet(TimeUnit.SECONDS.toNanos(2));
        assertEquals(TimeUnit.SECONDS.toNanos(3), access.tryStart(settings));
        clock.addAndGet(TimeUnit.SECONDS.toNanos(3));
        assertEquals(OK, access.await(settings));
        access.blocked(SIGN_IN);
        assertEquals(120, access.remainingSeconds(settings));
        assertEquals(SIGN_IN, access.await(settings));
        clock.addAndGet(TimeUnit.SECONDS.toNanos(119));
        assertEquals(1, access.remainingSeconds(settings));
        assertEquals(SIGN_IN, access.await(settings));
        clock.addAndGet(TimeUnit.SECONDS.toNanos(1));
        assertEquals(0, access.remainingSeconds(settings));
        assertEquals(OK, access.await(settings));
        access.blocked(BUSY);
        assertEquals(BUSY, access.await(settings));
        var disabled = new YouTubeSettings(true, 128, 44100, true, 30, 2, 16, 16, 0, 10, 5, 0, 0);
        assertEquals(OK, access.await(disabled));
        assertEquals(OK, access.await(disabled));
    }

    @Test
    void separatesBotChecksAndRateLimitsFromAccountOnlyVideos() {
        assertEquals(YouTubeFeed.Denial.BOT_CHECK, YouTubeFeed.classify("Sign in to confirm you’re not a bot."));
        assertEquals(YouTubeFeed.Denial.RATE_LIMIT, YouTubeFeed.classify("HTTP Error 429: Too Many Requests"));
        assertEquals(YouTubeFeed.Denial.SIGN_IN_REQUIRED, YouTubeFeed.classify("Sign in to confirm your age"));
        assertEquals(YouTubeFeed.Denial.OTHER, YouTubeFeed.classify("Video unavailable"));
    }
}
