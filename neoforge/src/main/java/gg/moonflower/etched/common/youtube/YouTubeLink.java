package gg.moonflower.etched.common.youtube;

import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Only an individual video ID crosses the network or reaches the server's media tools. */
public record YouTubeLink(String id, boolean music) {
    private static final Set<String> HOSTS = Set.of("youtube.com", "www.youtube.com", "m.youtube.com",
            "music.youtube.com", "youtu.be", "www.youtu.be");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern VIDEO_PATH = Pattern.compile("/(?:shorts|embed|live)/([A-Za-z0-9_-]{11})/?");
    private static final Pattern SHORT_PATH = Pattern.compile("/([A-Za-z0-9_-]{11})/?");

    public YouTubeLink {
        if (!validId(id)) throw new IllegalArgumentException("Invalid YouTube video ID");
    }

    public static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    public static boolean isProvider(URI uri) {
        return uri != null && uri.getHost() != null && HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT));
    }

    public static Optional<YouTubeLink> parse(URI uri) {
        if (!isProvider(uri) || uri.getRawUserInfo() != null || uri.getPort() != -1
                || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
            return Optional.empty();
        }

        boolean shortLink = uri.getHost().toLowerCase(Locale.ROOT).endsWith("youtu.be");
        String id = null;
        if (!shortLink && "/watch".equals(uri.getRawPath()) && uri.getRawQuery() != null) {
            for (String part : uri.getRawQuery().split("&")) {
                if (part.startsWith("v=")) {
                    if (id != null) return Optional.empty();
                    id = part.substring(2);
                }
            }
        } else {
            var match = (shortLink ? SHORT_PATH : VIDEO_PATH).matcher(uri.getRawPath());
            if (match.matches()) id = match.group(1);
        }
        return validId(id) ? Optional.of(new YouTubeLink(id, "music.youtube.com".equalsIgnoreCase(uri.getHost())))
                : Optional.empty();
    }

    public URI page() {
        return URI.create("https://" + (music ? "music" : "www") + ".youtube.com/watch?v=" + id);
    }
}
