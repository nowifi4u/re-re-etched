package gg.moonflower.etched.client.radio.net;

import gg.moonflower.etched.client.radio.RadioCancellation;
import gg.moonflower.etched.client.radio.RadioFailure;
import gg.moonflower.etched.client.radio.RecordStreamLoader;
import gg.moonflower.etched.client.radio.stream.RadioAudioStream;
import gg.moonflower.etched.client.radio.source.DiscTrackMetadata;
import gg.moonflower.etched.client.radio.source.RadioResolveContext;
import gg.moonflower.etched.client.radio.source.RadioResolveLimits;
import gg.moonflower.etched.client.radio.source.RadioResolvedSource;
import gg.moonflower.etched.client.radio.source.RadioSourceException;
import gg.moonflower.etched.client.radio.source.RadioSourceProgram;
import gg.moonflower.etched.client.radio.source.YandexMusicRadioSourceResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.Authenticator;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class YandexMusicResolverTest {
    private static final String API = "https://api.music.yandex.net";
    private static final String PAGE = "https://music.yandex.ru";
    private static final URI TRACK = URI.create(PAGE + "/album/81/track/1");
    private static final URI ALBUM = URI.create(PAGE + "/album/81");
    private static final String SONG = """
            {"id":"1","title":"Ночь","version":"Live","artists":[{"name":"A"},{"name":"B"}],
             "albums":[{"id":81}],"coverUri":"avatars.yandex.net/get-music-content/41/cover/%%"}
            """;
    private static final String SINGLE = "{\"result\":[" + SONG + "]}";
    private static final String INFO = """
            {"result":[{"codec":"aac","bitrateInKbps":320,"downloadInfoUrl":"https://storage.yandex.net/skip"},
            {"codec":"mp3","bitrateInKbps":64,"downloadInfoUrl":"https://storage.yandex.net/low"},
            {"codec":"mp3","bitrateInKbps":192,"downloadInfoUrl":"https://storage.yandex.net/high"}]}
            """;
    private final YandexMusicRadioSourceResolver resolver = new YandexMusicRadioSourceResolver();
    private final ArrayDeque<Reply> replies = new ArrayDeque<>();
    private final RadioCancellation cancel = new RadioCancellation();
    private final RadioNetworkPolicy policy = uri -> {};
    private final RadioHttpTransportImpl transport = new RadioHttpTransportImpl(Proxy.NO_PROXY, policy,
            Duration.ofSeconds(1), Duration.ofSeconds(1), 5, (uri, proxy) -> {
                var response = replies.removeFirst();
                assertEquals(response.getURL().toString(), uri.toString());
                return response;
            });
    private final RadioResolveContext context = new RadioResolveContext(transport, policy, cancel, RadioResolveLimits.DEFAULT);

    @Test void allowsOnlyRecognizedPublicPages() {
        for (String page : List.of("https://music.yandex.ru/track/1", "http://music.yandex.kz/album/1/",
                "https://music.yandex.by/users/name.test/playlists/8", "https://music.yandex.com/playlists/lk.123-abc",
                "https://m.music.yandex.ru/album/8/track/1?utm_source=share"))
            assertTrue(YandexMusicRadioSourceResolver.supportsPage(URI.create(page)), page);
        for (String page : List.of("https://music.yandex.ru.evil.org/track/1", "https://music.yandex.xyz/track/1",
                "https://music.yandex.ru:444/album/3", "ftp://music.yandex.ru/track/1", "https://a@music.yandex.ru/album/2",
                PAGE + "/users/../playlists/7", PAGE + "/users/x%2Fy/playlists/42", PAGE + "/track/1/more",
                PAGE + "/track/-1", PAGE + "/artist/1", PAGE + "/playlist/..", PAGE + "/album/2/track/3%2F"))
            assertFalse(YandexMusicRadioSourceResolver.supportsPage(URI.create(page)), page);
        var invalid = URI.create(PAGE + "/track/bad");
        assertTrue(resolver.supports(invalid));
        assertEquals(RadioFailure.Code.INVALID_URL,
                assertThrows(RadioSourceException.class, () -> resolver.resolveProgram(invalid, context)).code());
    }

    @Test void discUsesOnlyPublicMetadataAndStripsShareParameters() throws Exception {
        var request = reply(API + "/tracks/1", SINGLE);
        var labels = resolver.readDiscMetadata(URI.create(TRACK + "/?utm_source=share#test"), context);
        assertEquals(List.of(new DiscTrackMetadata(TRACK, "A, B", "Ночь (Live)")), labels);
        assertTrue(request.disconnected);
        assertTrue(replies.isEmpty());
        reply(API + "/tracks/1", SINGLE);
        assertEquals("https://avatars.yandex.net/get-music-content/41/cover/400x400",
                resolver.discArtwork(TRACK, context).orElseThrow().toString());
    }

    @Test void multiVolumeDiscPreservesOrderAndSkipsUnavailableTracks() throws Exception {
        reply(API + "/albums/81/with-tracks", """
                {"result":{"title":"Collection","artists":[{"name":"Both"}],"volumes":[
                [%s,{"id":99,"available":false}], [{"id":2,"title":"End"}]]}}
                """.formatted(SONG));
        assertEquals(List.of(new DiscTrackMetadata(ALBUM, "Both", "Collection"),
                        new DiscTrackMetadata(TRACK, "A, B", "Ночь (Live)"),
                        new DiscTrackMetadata(URI.create(PAGE + "/track/2"), "Unknown", "End")),
                resolver.readDiscMetadata(ALBUM, context));
    }

    @Test void userAndSharedPlaylistsSupportMissingTracksAndCoverFallbacks() throws Exception {
        String list = """
                {"result":{"title":"Mix","owner":{"login":"listener"},"cover":{"uri":"https://fake.yandex.net.evil/cover"},
                "tracks":[{},{"track":null},{"track":%s},{"track":{"id":2,"available":false}}]}}
                """.formatted(SONG);
        for (String path : List.of("/users/listener/playlists/42", "/playlist/lk.124-abc", "/playlists/lk.124-abc")) {
            URI input = URI.create(PAGE + path);
            String endpoint = API + path.replace("/playlists/lk.", "/playlist/lk.");
            reply(endpoint, list);
            var labels = resolver.readDiscMetadata(input, context);
            assertEquals(2, labels.size());
            assertEquals(new DiscTrackMetadata(input, "listener", "Mix"), labels.getFirst());
            assertEquals(TRACK, labels.getLast().page());
            reply(endpoint, list);
            assertEquals("avatars.yandex.net", resolver.discArtwork(input, context).orElseThrow().getHost());
        }
    }

    @Test void radioOpensFreshHighestBitrateMp3OnlyOnPlaybackAndClosesIt() throws Exception {
        reply(API + "/tracks/1", SINGLE);
        var program = resolver.resolveProgram(TRACK, context);
        assertEquals(RadioSourceProgram.Kind.SERVICE_TRACKS, program.kind());
        assertEquals("A, B — Ночь (Live)", program.tracks().getFirst().title());
        for (int attempt = 0; attempt < 2; attempt++) {
            reply(API + "/tracks/1/download-info", INFO);
            reply("https://storage.yandex.net/high", """
                    <download-info><host>storage.yandex.net</host><path>/sample.mp3</path><s>fixture</s><ts>123</ts></download-info>
                    """);
            String prefix = "https://storage.yandex.net/get-mp3/";
            URI[] requested = new URI[1];
            var routed = new RadioResolveContext((request, cancellation) -> {
                if (request.uri().getPath().startsWith("/get-mp3/")) {
                    requested[0] = request.uri();
                    reply(request.uri().toString(), "sample");
                }
                return transport.execute(request, cancellation);
            }, policy, cancel, RadioResolveLimits.DEFAULT);
            try (var audio = program.openTrack(0, routed)) {
                assertTrue(requested[0].toString().startsWith(prefix));
                assertTrue(requested[0].toString().endsWith("/123/sample.mp3"));
                assertEquals(RadioResolvedSource.Format.MP3, audio.format());
                assertEquals("sample", new String(audio.body().readAllBytes(), UTF_8));
            }
            assertTrue(replies.isEmpty());
        }
    }

    @Test void etchedAlbumTrackDecodesToPcmThroughTheRecordLoader() throws Exception {
        reply(API + "/albums/81/with-tracks", "{\"result\":{\"title\":\"Pair\",\"volumes\":[[" + SONG + "]]}}");
        var saved = resolver.readDiscMetadata(ALBUM, context).get(1);
        reply(API + "/tracks/1", SINGLE);
        reply(API + "/tracks/1/download-info", """
                {"result":[{"codec":"mp3","direct":true,"downloadInfoUrl":"https://storage.yandex.net/sample.mp3"}]}
                """);
        try (var mp3 = getClass().getResourceAsStream("/gg/moonflower/etched/client/radio/audio/stereo-long.mp3")) {
            assertNotNull(mp3);
            replies.add(new Reply("https://storage.yandex.net/sample.mp3", mp3.readAllBytes()));
        }
        try (var resolvers = Executors.newVirtualThreadPerTaskExecutor();
             var producers = Executors.newVirtualThreadPerTaskExecutor();
             var decoders = Executors.newVirtualThreadPerTaskExecutor()) {
            var loader = new RecordStreamLoader(resolver, scope -> new RadioResolveContext(
                    transport, policy, scope, RadioResolveLimits.DEFAULT), resolvers, producers, decoders);
            try (var load = loader.open(saved.page().toString(), false);
                 var audio = load.stream().get(10, TimeUnit.SECONDS)) {
                assertTrue(load.transfer(audio));
                int bytes = 0;
                for (int n; (n = audio.read(65536).remaining()) > 0; ) bytes += n;
                assertTrue(bytes > 100_000);
                assertEquals(RadioAudioStream.TerminalState.EOF,
                        audio.termination().toCompletableFuture().get(5, TimeUnit.SECONDS).state());
                assertTrue(replies.isEmpty());
            }
        }
    }

    @Test void prefersAnAvailableFullStreamAndStillAcceptsPreviewOnlyResponses() throws Exception {
        reply(API + "/tracks/1", SINGLE);
        var program = resolver.resolveProgram(TRACK, context);
        String preview = """
                {"codec":"mp3","bitrateInKbps":192,"preview":true,"direct":true,"downloadInfoUrl":"https://storage.yandex.net/preview"}
                """;
        String full = """
                {"codec":"mp3","bitrateInKbps":128,"preview":false,"direct":true,"downloadInfoUrl":"https://storage.yandex.net/full"}
                """;
        for (String variants : List.of(preview, full + "," + preview, preview + "," + full)) {
            reply(API + "/tracks/1/download-info", "{\"result\":[" + variants + "]}");
            String expected = variants.equals(preview) ? "preview" : "full";
            var media = reply("https://storage.yandex.net/" + expected, expected);
            try (var source = program.openTrack(0, context)) {
                assertEquals(expected, new String(source.body().readAllBytes(), UTF_8));
            }
            assertTrue(media.disconnected);
        }
    }

    @Test void malformedMissingAndMismatchedTracksAreRejected() {
        for (String body : List.of("invalid", "{", "{}", "{\"result\":[]}", "{\"error\":\"private\"}",
                "{\"result\":[{\"id\":\"2\",\"title\":\"Changed\"}]}", "{\"result\":[{\"id\":1,\"available\":false}]}")) {
            reply(API + "/tracks/1", body);
            var error = assertThrows(RadioSourceException.class, () -> resolver.resolveProgram(TRACK, context));
            assertEquals(RadioFailure.Code.YANDEX_UNAVAILABLE, error.code());
            assertFalse(error.getMessage().contains("private"));
        }
    }

    @Test void refusesUntrustedMediaAndExternalEntities() throws Exception {
        reply(API + "/tracks/1", SINGLE);
        var program = resolver.resolveProgram(TRACK, context);
        for (String url : List.of("http://storage.yandex.net/a", "https://storage.yandex.net.evil.org/b",
                "https://user@storage.yandex.net/c", "https://localhost/a", "https://storage.yandex.net:88/a")) {
            reply(API + "/tracks/1/download-info", INFO.replace("https://storage.yandex.net/high", url));
            assertThrows(RadioSourceException.class, () -> program.openTrack(0, context));
        }
        for (String xml : List.of("<!DOCTYPE x [<!ENTITY file SYSTEM 'file:///does-not-exist'>]><x>&file;</x>",
                "<x><host>example.org</host><path>/a</path><ts>5</ts><s>b</s></x>", "<broken>")) {
            reply(API + "/tracks/1/download-info", INFO);
            reply("https://storage.yandex.net/high", xml);
            assertThrows(RadioSourceException.class, () -> program.openTrack(0, context));
        }
    }

    @Test void reportsRegionAndAuthorizationDenialsWithoutFollowingRedirects() {
        for (var entry : Map.of(451, RadioFailure.Code.YANDEX_REGION, 401, RadioFailure.Code.YANDEX_AUTH,
                403, RadioFailure.Code.YANDEX_UNAVAILABLE, 302, RadioFailure.Code.TOO_MANY_REDIRECTS).entrySet()) {
            var response = reply(API + "/tracks/1", "private");
            response.status = entry.getKey();
            var failure = assertThrows(RadioSourceException.class, () -> resolver.resolveProgram(TRACK, context));
            assertEquals(entry.getValue(), failure.code());
            assertFalse(failure.recoverable());
            assertTrue(response.disconnected);
        }
    }

    @Test void limitsBodiesEntriesAndRequestsAndHonorsCancellation() {
        var small = new RadioResolveLimits(4, 1024, 1, 200, 1, 1);
        var limited = new RadioResolveContext(transport, policy, cancel, small);
        reply(API + "/albums/81/with-tracks", "{\"result\":{\"volumes\":[[" + SONG + "," + SONG + "]]}}");
        assertEquals(RadioFailure.Code.RESOURCE_LIMIT,
                assertThrows(RadioSourceException.class, () -> resolver.readDiscMetadata(ALBUM, limited)).code());
        assertEquals(RadioFailure.Code.RESOURCE_LIMIT,
                assertThrows(RadioSourceException.class, () -> resolver.readDiscMetadata(TRACK, limited)).code());
        reply(API + "/tracks/1", "x".repeat(1025));
        assertEquals(RadioFailure.Code.RESOURCE_LIMIT, assertThrows(RadioSourceException.class,
                () -> resolver.readDiscMetadata(TRACK, new RadioResolveContext(transport, policy, cancel, small))).code());
        cancel.cancel();
        assertThrows(CancellationException.class, () -> resolver.resolveProgram(TRACK, context));
    }

    @Test void credentialsAreRestrictedToTheExactDownloadInfoEndpoint(@TempDir Path temp) throws Exception {
        var file = temp.resolve("token");
        assertThrows(RadioSourceException.class, () -> YandexMusicTransport.readToken(file));
        Files.writeString(file, "test-fixture\n");
        assertEquals("test-fixture", YandexMusicTransport.readToken(file));
        for (String invalid : List.of("", "auth\r\nBad-Header: 1", "x".repeat(4097))) {
            Files.writeString(file, invalid);
            var error = assertThrows(RadioSourceException.class, () -> YandexMusicTransport.readToken(file));
            assertEquals(RadioFailure.Code.YANDEX_AUTH, error.code());
            assertNull(error.getCause());
        }
        String endpoint = API + "/tracks/1/download-info";
        assertTrue(YandexMusicTransport.allowCredentials(URI.create(endpoint)));
        for (String bad : List.of(API + "/tracks/1", endpoint + "?x=1", endpoint + "#fragment",
                endpoint.replace("https:", "http:"), endpoint.replace("api.", "user@api."),
                endpoint.replace(".net/", ".net.example.org/"), endpoint.replace("/1/", "/%2F/")))
            assertFalse(YandexMusicTransport.allowCredentials(URI.create(bad)), bad);
    }

    private Reply reply(String url, String body) {
        try {
            var response = new Reply(url, body.getBytes(UTF_8));
            replies.add(response);
            return response;
        } catch (java.net.MalformedURLException invalid) {
            throw new AssertionError(invalid);
        }
    }

    private static final class Reply extends HttpURLConnection {
        final byte[] bytes;
        int status = 200;
        boolean disconnected;

        Reply(String url, byte[] bytes) throws java.net.MalformedURLException {
            super(URI.create(url).toURL());
            this.bytes = bytes;
        }

        @Override public void connect() { connected = true; }
        @Override public void disconnect() { disconnected = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public void setAuthenticator(Authenticator authenticator) {}
        @Override public int getResponseCode() { return status; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public InputStream getErrorStream() { return getInputStream(); }
        @Override public Map<String, List<String>> getHeaderFields() { return Map.of(); }
    }
}
