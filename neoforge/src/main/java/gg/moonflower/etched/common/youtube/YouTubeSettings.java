package gg.moonflower.etched.common.youtube;

import java.util.List;

/** Immutable snapshot for an individual stream. Only numeric and boolean settings reach media tools. */
public record YouTubeSettings(boolean enabled, int bitrateKbps, int sampleRateHz, boolean stereo,
                              int maxDurationMinutes, int maxStreams, int maxListeners, int maxPerPlayer,
                              int cooldownSeconds, int timeoutSeconds, int socketTimeoutSeconds,
                              int startIntervalSeconds, int backoffSeconds) {
    static final int STREAM_LIMIT = 16;
    static final List<Integer> BITRATES = List.of(64, 80, 96, 112, 128, 160, 192, 224, 256, 320);
    static final List<Integer> SAMPLE_RATES = List.of(32000, 44100, 48000);
    public static final YouTubeSettings DEFAULT = new YouTubeSettings(
            true, 128, 44100, true, 360, 4, 32, 2, 2, 45, 10, 5, 120);

    public String quality() {
        return bitrateKbps + " kbps, " + sampleRateHz + " Hz, " + (stereo ? "stereo" : "mono");
    }
}
