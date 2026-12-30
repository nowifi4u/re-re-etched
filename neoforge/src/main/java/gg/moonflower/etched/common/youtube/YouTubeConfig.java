package gg.moonflower.etched.common.youtube;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config. Changes affect new conversions, leaving existing pipelines intact. */
public final class YouTubeConfig {
    private final ModConfigSpec.BooleanValue enabled;
    private final ModConfigSpec.ConfigValue<Integer> bitrate;
    private final ModConfigSpec.ConfigValue<Integer> sampleRate;
    private final ModConfigSpec.BooleanValue stereo;
    private final ModConfigSpec.IntValue duration;
    private final ModConfigSpec.IntValue streams;
    private final ModConfigSpec.IntValue listeners;
    private final ModConfigSpec.IntValue perPlayer;
    private final ModConfigSpec.IntValue cooldown;
    private final ModConfigSpec.IntValue timeout;
    private final ModConfigSpec.IntValue socketTimeout;

    public YouTubeConfig(ModConfigSpec.Builder builder) {
        var defaults = YouTubeSettings.DEFAULT;
        builder.push("YouTube");
        enabled = builder.comment("Allow YouTube and YouTube Music videos on radios and discs.")
                .define("enabled", defaults.enabled());
        // NeoForge passes null to validators for keys missing from older server configs.
        bitrate = builder.comment("MP3 bitrate sent to each listener in kilobits per second. Allowed values " + YouTubeSettings.BITRATES)
                .define("bitrateKbps", defaults.bitrateKbps(), v -> v instanceof Integer && YouTubeSettings.BITRATES.contains(v));
        sampleRate = builder.comment("MP3 sample rate in Hz. Allowed values " + YouTubeSettings.SAMPLE_RATES)
                .define("sampleRateHz", defaults.sampleRateHz(), v -> v instanceof Integer && YouTubeSettings.SAMPLE_RATES.contains(v));
        stereo = builder.comment("Encode two channels. Clients may still mix positional audio to mono.")
                .define("stereo", defaults.stereo());
        duration = builder.comment("Reject longer videos before streaming.")
                .defineInRange("maxDurationMinutes", defaults.maxDurationMinutes(), 1, 1440);
        streams = builder.comment("Maximum simultaneous conversions. Listeners can share a conversion.")
                .defineInRange("maxStreams", defaults.maxStreams(), 1, YouTubeSettings.STREAM_LIMIT);
        listeners = builder.comment("Maximum total listening devices across all players.")
                .defineInRange("maxListeners", defaults.maxListeners(), 1, 128);
        perPlayer = builder.comment("Maximum listening devices per player.")
                .defineInRange("maxPerPlayer", defaults.maxPerPlayer(), 1, 16);
        cooldown = builder.comment("Minimum time between new conversions started by one player.")
                .defineInRange("cooldownSeconds", defaults.cooldownSeconds(), 0, 60);
        timeout = builder.comment("Release stalled streams after this many seconds at 20 TPS. Clients wait up to 60 seconds.")
                .defineInRange("timeoutSeconds", defaults.timeoutSeconds(), 10, 55);
        socketTimeout = builder.comment("Timeout for each network operation by yt-dlp.")
                .defineInRange("socketTimeoutSeconds", defaults.socketTimeoutSeconds(), 1, 45);
        builder.pop();
    }

    public boolean enabled() {
        return enabled.get();
    }

    public YouTubeSettings settings() {
        return new YouTubeSettings(enabled(), bitrate.get(), sampleRate.get(), stereo.get(), duration.get(),
                streams.get(), listeners.get(), perPlayer.get(), cooldown.get(), timeout.get(), socketTimeout.get());
    }
}
