package gg.moonflower.etched.common.youtube;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import gg.moonflower.etched.client.radio.RadioCancellation;
import gg.moonflower.etched.client.radio.net.RadioHttpRequest;
import gg.moonflower.etched.client.radio.net.RadioHttpTransport;
import gg.moonflower.etched.client.radio.source.DiscTrackMetadata;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** Check the public label on the server without starting a media process while the player types. */
public final class YouTubeMetadata {
    private static final int MAX_BYTES = 16 * 1024;

    private YouTubeMetadata() {}

    public static DiscTrackMetadata read(YouTubeLink video, RadioHttpTransport transport,
                                         RadioCancellation cancellation) throws IOException {
        if (!YouTubeTools.server().installed()) throw new IOException("YouTube tools are not installed");
        var endpoint = URI.create("https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3D"
                + video.id());
        try (var response = transport.execute(RadioHttpRequest.resource(endpoint).withMaxRedirects(0), cancellation)) {
            if (response.statusCode() != 200) throw new IOException("YouTube metadata unavailable");
            return parse(video, response.body().readNBytes(MAX_BYTES + 1));
        }
    }

    static DiscTrackMetadata parse(YouTubeLink video, byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("YouTube metadata too large");
        try {
            JsonObject data = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            return new DiscTrackMetadata(video.page(), field(data, "author_name"), field(data, "title"));
        } catch (IllegalStateException | JsonParseException invalid) {
            throw new IOException("Invalid YouTube metadata", invalid);
        }
    }

    private static String field(JsonObject object, String key) throws IOException {
        var value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank() || value.getAsString().length() > 512) {
            throw new IOException("Invalid YouTube label");
        }
        return value.getAsString();
    }
}
