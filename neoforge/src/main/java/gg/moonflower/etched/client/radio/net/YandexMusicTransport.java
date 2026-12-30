package gg.moonflower.etched.client.radio.net;

import gg.moonflower.etched.client.radio.RadioFailure;
import gg.moonflower.etched.client.radio.source.RadioResolveContext;
import gg.moonflower.etched.client.radio.source.RadioSourceException;
import gg.moonflower.etched.neoforge.Etched;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** A client-only transport for one track's download-info request. */
public final class YandexMusicTransport {
    private YandexMusicTransport() {}

    public static RadioHttpTransport playback(RadioResolveContext context) throws RadioSourceException {
        if (!Etched.YANDEX_USE_OAUTH.get()) return context.transport();
        String token = readToken(FMLPaths.CONFIGDIR.get().resolve("etched-yandex-token.txt"));
        return new RadioHttpTransportImpl(Minecraft.getInstance().getProxy(), context.networkPolicy(),
                RadioHttpTransportImpl.DEFAULT_CONNECT_TIMEOUT, RadioHttpTransportImpl.DEFAULT_READ_TIMEOUT, 0,
                (uri, proxy) -> {
                    if (!allowCredentials(uri)) throw new IOException("Unexpected Yandex Music API address");
                    var connection = (HttpURLConnection) uri.toURL().openConnection(proxy);
                    connection.setRequestProperty("Authorization", "OAuth " + token);
                    return connection;
                });
    }

    static boolean allowCredentials(URI uri) {
        return "https".equals(uri.getScheme()) && "api.music.yandex.net".equals(uri.getRawAuthority())
                && uri.getRawQuery() == null && uri.getRawFragment() == null
                && uri.getRawPath().matches("/tracks/[0-9]{1,20}/download-info");
    }

    static String readToken(Path file) throws RadioSourceException {
        try (var input = Files.newInputStream(file)) {
            byte[] data = input.readNBytes(4097);
            String token = new String(data, StandardCharsets.US_ASCII).strip();
            if (data.length <= 4096 && token.matches("[A-Za-z0-9._~+/-]+=*")) return token;
        } catch (IOException ignored) {
            // No credential, path or I/O exception is retained in the radio session.
        }
        throw new RadioSourceException(RadioFailure.Code.YANDEX_AUTH, false,
                "Missing or invalid local Yandex Music token file", null);
    }
}
