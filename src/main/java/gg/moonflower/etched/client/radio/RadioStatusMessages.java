package gg.moonflower.etched.client.radio;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public final class RadioStatusMessages {

    private static final String PREFIX = "screen.etched.radio.";

    private RadioStatusMessages() {
    }

    @Nullable
    static Component forSnapshot(RadioSession.Snapshot snapshot) {
        return switch (snapshot.state()) {
            case STOPPED -> null;
            case RESOLVING -> Component.translatable(PREFIX + "status.resolving");
            case CONNECTING -> Component.translatable(PREFIX + "status.connecting");
            case BUFFERING -> Component.translatable(PREFIX + "status.buffering");
            case PLAYING -> snapshot.streamTitle() == null
                    ? Component.translatable("sound_source.etched.radio")
                    : Component.literal(snapshot.streamTitle());
            case RECONNECT_WAIT -> Component.translatable(PREFIX + "status.reconnecting");
            case FAILED -> failure(snapshot.failure());
        };
    }

    public static Component forRecordFailure(Component title, @Nullable Throwable cause) {
        var failure = RadioReconnectPolicy.classifyCause(cause).orElse(null);
        if (failure != null && (failure.code() == RadioFailure.Code.SOUNDCLOUD_PROTECTED
                || failure.code() == RadioFailure.Code.YANDEX_REGION
                || failure.code() == RadioFailure.Code.YANDEX_AUTH
                || failure.code() == RadioFailure.Code.YANDEX_UNAVAILABLE
                || failure.code() == RadioFailure.Code.YOUTUBE_DISABLED
                || failure.code() == RadioFailure.Code.YOUTUBE_SIGN_IN
                || failure.code() == RadioFailure.Code.YOUTUBE_FAILED)) {
            return failure(failure);
        }
        return Component.translatable("record.etched.downloadFail", title);
    }

    private static Component failure(@Nullable RadioFailure failure) {
        if (failure == null) {
            return Component.translatable(PREFIX + "error.playback");
        }
        String suffix = switch (failure.code()) {
            case SOUNDCLOUD_PROTECTED -> "soundcloud_protected";
            case YANDEX_REGION -> "yandex_region";
            case YANDEX_AUTH -> "yandex_auth";
            case YANDEX_UNAVAILABLE -> "yandex_unavailable";
            case YOUTUBE_DISABLED -> "youtube_disabled";
            case YOUTUBE_SIGN_IN -> "youtube_sign_in";
            case YOUTUBE_FAILED -> "youtube_failed";
            case INVALID_URL -> "invalid_url";
            case BLOCKED_ADDRESS, UNSAFE_HTTP_STATE -> "blocked_address";
            case CONNECT_TIMEOUT, READ_TIMEOUT -> "timeout";
            case UNSUPPORTED_HLS, UNSUPPORTED_AAC, UNSUPPORTED_AUDIO -> "unsupported_audio";
            case PLAYLIST_TOO_LARGE, RESOURCE_LIMIT -> "resource_limit";
            default -> "playback";
        };
        return Component.translatable(PREFIX + "error." + suffix);
    }
}
