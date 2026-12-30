package gg.moonflower.etched.client.radio.source;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gg.moonflower.etched.client.radio.RadioFailure;
import gg.moonflower.etched.client.radio.net.RadioHttpTransport;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;

import static gg.moonflower.etched.client.radio.source.YandexMusicApi.text;
import static gg.moonflower.etched.client.radio.source.YandexMusicApi.unavailable;

/** Adapted from BazZziliuS/etched's YandexMusicSource (GPL-3.0). Only permanent pages go on discs. */
public final class YandexMusicRadioSourceResolver implements RadioSourceProgramResolver {
    private final PlaybackTransport playback;

    @FunctionalInterface
    interface PlaybackTransport {
        RadioHttpTransport forTrack(RadioResolveContext context) throws RadioSourceException;
    }

    public YandexMusicRadioSourceResolver() {
        this(RadioResolveContext::transport);
    }

    YandexMusicRadioSourceResolver(PlaybackTransport playback) {
        this.playback = playback;
    }

    @Override public boolean supports(URI input) {
        return YandexMusicLink.provider(input);
    }

    public static boolean supportsPage(URI input) {
        return YandexMusicLink.parse(input).isPresent();
    }

    @Override public RadioSourceProgram resolveProgram(URI input, RadioResolveContext context) throws RadioSourceException {
        var catalog = catalog(input, context);
        var tracks = catalog.tracks().stream().map(track -> {
            var label = track.label();
            String id = track.id();
            return new RadioSourceProgram.Track(label.page(), label.artist() + " — " + label.title(),
                    next -> YandexMusicStream.open(id, playback.forTrack(next), next));
        }).toList();
        return new RadioSourceProgram(RadioSourceProgram.Kind.SERVICE_TRACKS, catalog.header().page(), tracks);
    }

    public List<DiscTrackMetadata> readDiscMetadata(URI input, RadioResolveContext context) throws RadioSourceException {
        var catalog = catalog(input, context);
        var result = new ArrayList<DiscTrackMetadata>();
        result.add(catalog.header());
        if (catalog.collection()) catalog.tracks().forEach(track -> result.add(track.label()));
        return List.copyOf(result);
    }

    public Optional<URI> discArtwork(URI input, RadioResolveContext context) throws RadioSourceException {
        return catalog(input, context).artwork();
    }

    private record Track(String id, DiscTrackMetadata label, JsonObject data) {}
    private record Catalog(DiscTrackMetadata header, boolean collection, List<Track> tracks, Optional<URI> artwork) {}

    private static Catalog catalog(URI input, RadioResolveContext context) throws RadioSourceException {
        var link = YandexMusicLink.parse(input).orElseThrow(() -> new RadioSourceException(
                RadioFailure.Code.INVALID_URL, false, "Expected a Yandex Music track, album or playlist", null));
        var result = YandexMusicApi.result(link.endpoint(), context.transport(), context);
        var tracks = new ArrayList<Track>();
        if (link.trackId() != null) {
            var items = result.isJsonArray() ? result.getAsJsonArray() : null;
            if (items == null || items.isEmpty()) throw unavailable();
            addTrack(items.get(0), link, tracks, context);
            if (tracks.isEmpty() || !tracks.getFirst().id().equals(link.trackId())) throw unavailable();
            var single = tracks.getFirst();
            return new Catalog(single.label(), false, tracks, artwork(single.data()));
        }
        if (!result.isJsonObject()) throw unavailable();
        var container = result.getAsJsonObject();
        String artist;
        if (link.endpoint().startsWith("/albums/")) {
            artist = artist(container);
            for (var volume : array(container, "volumes")) {
                if (!volume.isJsonArray()) throw unavailable();
                for (var track : volume.getAsJsonArray()) addTrack(track, link, tracks, context);
            }
        } else {
            var owner = object(container, "owner");
            artist = text(owner, "name", text(owner, "login", "Unknown"));
            for (var entry : array(container, "tracks")) {
                if (!entry.isJsonObject()) throw unavailable();
                addTrack(entry.getAsJsonObject().get("track"), link, tracks, context);
            }
        }
        if (tracks.isEmpty()) throw unavailable();
        var header = DiscTrackMetadata.checked(link.page(), artist, title(container), context);
        return new Catalog(header, true, tracks, artwork(container).or(() -> artwork(tracks.getFirst().data())));
    }

    private static void addTrack(JsonElement entry, YandexMusicLink link, List<Track> tracks,
                                 RadioResolveContext context) throws RadioSourceException {
        context.cancellation().throwIfCancelled();
        context.budget().consumeEntries(1);
        // Playlists can contain removed tracks and entries without an embedded track.
        if (entry == null || !entry.isJsonObject()) return;
        var track = entry.getAsJsonObject();
        if (!"true".equals(text(track, "available", "true"))) return;
        String id = text(track, "id", "");
        if (!id.matches("[0-9]{1,20}")) return;
        URI page = link.page();
        if (link.trackId() == null) {
            var albums = array(track, "albums");
            String album = !albums.isEmpty() && albums.get(0).isJsonObject()
                    ? text(albums.get(0).getAsJsonObject(), "id", "") : "";
            page = page.resolve((album.matches("[0-9]{1,20}") ? "/album/" + album : "") + "/track/" + id);
        }
        var label = DiscTrackMetadata.checked(page, artist(track), title(track), context);
        tracks.add(new Track(id, label, track));
    }

    private static String artist(JsonObject data) {
        var names = new StringJoiner(", ");
        for (var artist : array(data, "artists")) {
            if (artist.isJsonObject()) {
                var name = text(artist.getAsJsonObject(), "name", "");
                if (!name.isBlank()) names.add(name);
            }
        }
        return names.length() == 0 ? "Unknown" : names.toString();
    }

    private static String title(JsonObject data) throws RadioSourceException {
        String title = text(data, "title", "");
        if (title.isBlank()) throw unavailable();
        String version = text(data, "version", "");
        return version.isBlank() ? title : title + " (" + version + ")";
    }

    private static Optional<URI> artwork(JsonObject data) {
        String uri = text(object(data, "cover"), "uri", text(data, "coverUri", text(data, "ogImage", "")));
        if (uri.isBlank()) return Optional.empty();
        try {
            String path = uri.replace("%%", "400x400");
            URI art = URI.create(path.startsWith("https://") ? path : "https://" + path);
            if (art.getRawUserInfo() == null && art.getPort() == -1 && art.getHost() != null
                    && (art.getHost().equals("avatars.yandex.net") || art.getHost().equals("avatars.mds.yandex.net")))
                return Optional.of(art);
        } catch (IllegalArgumentException ignored) {
            // Missing or malformed artwork should never prevent playback.
        }
        return Optional.empty();
    }

    private static JsonArray array(JsonObject data, String key) {
        var value = data.get(key);
        return value != null && value.isJsonArray() ? value.getAsJsonArray() : new JsonArray();
    }

    private static JsonObject object(JsonObject data, String key) {
        var value = data.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }
}
