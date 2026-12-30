package gg.moonflower.etched.common.youtube;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Local and server conversions use independent config specs. */
public final class YouTubeConfig {
    private final ModConfigSpec.BooleanValue enabled;
    private final ModConfigSpec.BooleanValue logPlayback;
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
    private final ModConfigSpec.IntValue startInterval;
    private final ModConfigSpec.IntValue backoff;

    public YouTubeConfig(ModConfigSpec.Builder builder) {
        this(builder, false);
    }

    public YouTubeConfig(ModConfigSpec.Builder builder, boolean client) {
        var defaults = YouTubeSettings.DEFAULT;
        builder.push("YouTube");
        enabled = builder.comment(client
                ? "Play YouTube videos on this client. The local JAR connects directly. The portable JAR uses the server."
                : "Allow YouTube and YouTube Music videos on radios and discs.")
                .define("enabled", defaults.enabled());
        logPlayback = builder.comment("Log playback activity without video IDs or URLs. Warnings are always logged.")
                .define("logPlayback", true);
        // Keep local preferences when a player swaps between client variants.
        if (client) builder.comment("Only used by the local playback JAR. The server controls quality for relay clients.")
                .push("Local");
        // NeoForge passes null to validators for keys missing from older server configs.
        bitrate = builder.comment("MP3 bitrate in kilobits per second. Allowed values " + YouTubeSettings.BITRATES)
                .define("bitrateKbps", defaults.bitrateKbps(), v -> v instanceof Integer && YouTubeSettings.BITRATES.contains(v));
        sampleRate = builder.comment("MP3 sample rate in Hz. Allowed values " + YouTubeSettings.SAMPLE_RATES)
                .define("sampleRateHz", defaults.sampleRateHz(), v -> v instanceof Integer && YouTubeSettings.SAMPLE_RATES.contains(v));
        stereo = builder.comment("Encode two channels. Clients may still mix positional audio to mono.")
                .define("stereo", defaults.stereo());
        duration = builder.comment("Reject longer videos before streaming.")
                .defineInRange("maxDurationMinutes", defaults.maxDurationMinutes(), 1, 1440);
        streams = builder.comment("Maximum simultaneous conversions. Listeners can share a conversion.")
                .defineInRange("maxStreams", client ? 2 : defaults.maxStreams(), 1, YouTubeSettings.STREAM_LIMIT);
        listeners = client ? null : builder.comment("Maximum total listening devices across all players.")
                .defineInRange("maxListeners", defaults.maxListeners(), 1, 128);
        perPlayer = client ? null : builder.comment("Maximum listening devices per player.")
                .defineInRange("maxPerPlayer", defaults.maxPerPlayer(), 1, 16);
        cooldown = builder.comment("Minimum time between new conversions started by one player.")
                .defineInRange("cooldownSeconds", defaults.cooldownSeconds(), 0, 60);
        timeout = builder.comment("Release stalled streams after this many seconds at 20 ticks per second.")
                .defineInRange("timeoutSeconds", defaults.timeoutSeconds(), 10, 55);
        socketTimeout = builder.comment("Timeout for each network operation by yt-dlp.")
                .defineInRange("socketTimeoutSeconds", defaults.socketTimeoutSeconds(), 1, 45);
        startInterval = builder.comment("Seconds between new YouTube downloads on this machine. Shared listeners do not wait.")
                .defineInRange("startIntervalSeconds", defaults.startIntervalSeconds(), 0, 30);
        backoff = builder.comment("Pause new downloads after YouTube requests bot verification or rate-limits this connection.")
                .defineInRange("backoffSeconds", defaults.backoffSeconds(), 0, 3600);
        if (client) builder.pop();
        builder.pop();
    }

    public boolean enabled() {
        return enabled.get();
    }

    public boolean logPlayback() {
        return logPlayback.get();
    }

    public String summary() {
        if (!enabled()) return "disabled";
        if (listeners == null) return YouTubeBundle.localClient() ? "local playback, " + settings().quality() : "server relay";
        return "server relay, " + settings().quality();
    }

    public YouTubeSettings settings() {
        return new YouTubeSettings(enabled(), bitrate.get(), sampleRate.get(), stereo.get(), duration.get(),
                streams.get(), listeners == null ? 16 : listeners.get(), perPlayer == null ? 16 : perPlayer.get(),
                cooldown.get(), timeout.get(), socketTimeout.get(), startInterval.get(), backoff.get());
    }
}
