package gg.moonflower.etched.client.radio.source;

import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Only identifiers from a recognized page are used to construct API requests. */
record YandexMusicLink(URI page, String endpoint, String trackId) {
    private static final Pattern HOST = Pattern.compile("(?:www\\.|m\\.)?music\\.yandex\\.(?:ru|com|by|kz|uz|ua|com\\.tr)");
    private static final String ID = "([0-9]{1,20})";
    private static final String NAME = "([a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,127})";
    private static final Pattern TRACK = Pattern.compile("/(?:album/[0-9]{1,20}/)?track/" + ID);
    private static final Pattern ALBUM = Pattern.compile("/album/" + ID);
    private static final Pattern USER_PLAYLIST = Pattern.compile("/users/" + NAME + "/playlists/" + ID);
    private static final Pattern PLAYLIST = Pattern.compile("/playlists?/" + NAME);

    static boolean provider(URI uri) {
        return uri != null && uri.getHost() != null
                && HOST.matcher(uri.getHost().toLowerCase(Locale.ROOT)).matches();
    }

    static Optional<YandexMusicLink> parse(URI input) {
        if (!provider(input) || input.getRawUserInfo() != null || input.getPort() != -1
                || !("http".equalsIgnoreCase(input.getScheme()) || "https".equalsIgnoreCase(input.getScheme())))
            return Optional.empty();
        String path = input.getRawPath();
        if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        URI page = URI.create("https://" + input.getHost().toLowerCase(Locale.ROOT) + path);
        var track = TRACK.matcher(path);
        if (track.matches())
            return Optional.of(new YandexMusicLink(page, "/tracks/" + track.group(1), track.group(1)));
        var album = ALBUM.matcher(path);
        if (album.matches())
            return Optional.of(new YandexMusicLink(page, "/albums/" + album.group(1) + "/with-tracks", null));
        var user = USER_PLAYLIST.matcher(path);
        if (user.matches())
            return Optional.of(new YandexMusicLink(page, "/users/" + user.group(1) + "/playlists/" + user.group(2), null));
        var playlist = PLAYLIST.matcher(path);
        if (playlist.matches())
            return Optional.of(new YandexMusicLink(page, "/playlist/" + playlist.group(1), null));
        return Optional.empty();
    }
}
