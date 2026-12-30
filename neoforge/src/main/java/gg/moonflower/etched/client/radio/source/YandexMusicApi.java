package gg.moonflower.etched.client.radio.source;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import gg.moonflower.etched.client.radio.RadioFailure;
import gg.moonflower.etched.client.radio.net.RadioHttpRequest;
import gg.moonflower.etched.client.radio.net.RadioHttpResponse;
import gg.moonflower.etched.client.radio.net.RadioHttpTransport;
import gg.moonflower.etched.client.radio.net.RadioTransportException;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

final class YandexMusicApi {
    private static final String API = "https://api.music.yandex.net";

    private YandexMusicApi() {}

    static String text(JsonObject data, String key, String fallback) {
        var value = data.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
    }

    static JsonElement result(String endpoint, RadioHttpTransport transport, RadioResolveContext context)
            throws RadioSourceException {
        String body = read(URI.create(API + endpoint), transport, context, context.limits().maxPlaylistBytes());
        try {
            var json = JsonParser.parseString(body);
            if (json.isJsonObject() && !json.getAsJsonObject().has("error")) {
                var value = json.getAsJsonObject().get("result");
                if (value != null && !value.isJsonNull()) return value;
            }
        } catch (JsonParseException ignored) {
            // Do not retain response text or temporary URLs in a session.
        }
        throw unavailable();
    }

    static String read(URI uri, RadioHttpTransport transport, RadioResolveContext context, int limit)
            throws RadioSourceException {
        try (var response = request(uri, transport, context)) {
            if (response.contentLength().orElse(0) > limit) throw oversized();
            byte[] data = response.body().readNBytes(limit + 1);
            if (data.length > limit) throw oversized();
            return new String(data, StandardCharsets.UTF_8);
        } catch (RadioSourceException error) {
            throw error;
        } catch (RadioTransportException error) {
            throw RadioSourceException.fromTransport(error);
        } catch (IOException error) {
            throw new RadioSourceException(RadioFailure.Code.UNKNOWN, true, "Yandex Music response interrupted", null);
        }
    }

    static RadioHttpResponse request(URI uri, RadioHttpTransport transport, RadioResolveContext context)
            throws RadioSourceException {
        context.cancellation().throwIfCancelled();
        context.budget().consumeSteps(1);
        RadioHttpResponse response;
        try {
            response = transport.execute(RadioHttpRequest.resource(uri).withMaxRedirects(0), context.cancellation());
        } catch (RadioTransportException error) {
            throw RadioSourceException.fromTransport(error);
        }
        try {
            int status = response.statusCode();
            if (status != 200) LogUtils.getLogger().debug("Yandex Music returned HTTP {}", status);
            if (status == 451)
                throw new RadioSourceException(RadioFailure.Code.YANDEX_REGION, false,
                        "Yandex Music is unavailable on this network", null);
            if (status == 401 && "api.music.yandex.net".equals(uri.getHost()))
                throw new RadioSourceException(RadioFailure.Code.YANDEX_AUTH, false,
                        "Yandex Music rejected authorization", null);
            if (status == 403 || status == 404) throw unavailable();
            RadioHttpStatus.requireSuccess(response, "Yandex Music");
            return response;
        } catch (RadioSourceException error) {
            response.close();
            throw error;
        }
    }

    static RadioSourceException unavailable() {
        return new RadioSourceException(RadioFailure.Code.YANDEX_UNAVAILABLE, false,
                "No playable Yandex Music source", null);
    }

    private static RadioSourceException oversized() {
        return new RadioSourceException(RadioFailure.Code.RESOURCE_LIMIT, false,
                "Yandex Music metadata exceeded the size limit", null);
    }
}
