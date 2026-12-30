package gg.moonflower.etched.client.radio.source;

import com.google.gson.JsonObject;
import gg.moonflower.etched.client.radio.net.RadioHttpTransport;
import org.apache.commons.codec.digest.DigestUtils;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.util.List;
import java.util.Locale;

import static gg.moonflower.etched.client.radio.source.YandexMusicApi.text;
import static gg.moonflower.etched.client.radio.source.YandexMusicApi.unavailable;

/** The download-info protocol from BazZziliuS/etched, applied to the variant granted to this listener. */
final class YandexMusicStream {
    private static final String SIGN_SALT = "XGRlBW9FXlekgbPrRHuSiA";

    private YandexMusicStream() {}

    static RadioResolvedSource open(String id, RadioHttpTransport api, RadioResolveContext context)
            throws RadioSourceException {
        var variants = YandexMusicApi.result("/tracks/" + id + "/download-info", api, context);
        if (!variants.isJsonArray()) throw unavailable();
        JsonObject best = null;
        boolean bestIsPreview = true;
        int highest = -1;
        for (var option : variants.getAsJsonArray()) {
            if (!option.isJsonObject()) continue;
            var info = option.getAsJsonObject();
            if (!"mp3".equals(text(info, "codec", "")) || text(info, "downloadInfoUrl", "").isBlank()) continue;
            int bitrate;
            try {
                bitrate = Integer.parseInt(text(info, "bitrateInKbps", "0"));
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (bitrate < 0) continue;
            boolean preview = Boolean.parseBoolean(text(info, "preview", "false"));
            if ((bestIsPreview && !preview) || (preview == bestIsPreview && bitrate > highest)) {
                bestIsPreview = preview;
                highest = bitrate;
                best = info;
            }
        }
        if (best == null) throw unavailable();

        // Only the API request above can carry OAuth. Metadata and media use the normal anonymous transport.
        URI media = mediaUri(text(best, "downloadInfoUrl", ""));
        if (!"true".equals(text(best, "direct", "false"))) {
            var xml = YandexMusicApi.read(media, context.transport(), context, 16 * 1024);
            media = resolveLocation(xml);
        }
        var response = YandexMusicApi.request(media, context.transport(), context);
        return new RadioResolvedSource(response, RadioResolvedSource.Format.MP3, new byte[0],
                List.of(), context.cancellation());
    }

    private static URI mediaUri(String url) throws RadioSourceException {
        try {
            var uri = URI.create(url);
            if ("https".equals(uri.getScheme()) && uri.getPort() == -1 && uri.getRawUserInfo() == null
                    && uri.getHost() != null && uri.getRawFragment() == null) {
                var host = uri.getHost().toLowerCase(Locale.ROOT);
                if (host.endsWith(".yandex.net") || host.endsWith(".yandex.ru")) return uri;
            }
        } catch (IllegalArgumentException ignored) {
            // Do not include an expiring media address in the error.
        }
        throw unavailable();
    }

    private static URI resolveLocation(String xml) throws RadioSourceException {
        try {
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            var root = builder.parse(new InputSource(new StringReader(xml))).getDocumentElement();
            String host = field(root, "host");
            String path = field(root, "path");
            String ts = field(root, "ts");
            if (!host.matches("[A-Za-z0-9.-]+") || !path.startsWith("/") || path.length() < 2
                    || !ts.matches("[0-9]+")) throw unavailable();
            String sign = DigestUtils.md5Hex(SIGN_SALT + path.substring(1) + field(root, "s"));
            return mediaUri("https://" + host + "/get-mp3/" + sign + "/" + ts + path);
        } catch (SAXException | IOException | ParserConfigurationException malformed) {
            throw unavailable();
        }
    }

    private static String field(Element root, String name) throws RadioSourceException {
        var fields = root.getElementsByTagName(name);
        if (fields.getLength() != 1 || fields.item(0).getTextContent().isBlank()) throw unavailable();
        return fields.item(0).getTextContent();
    }
}
