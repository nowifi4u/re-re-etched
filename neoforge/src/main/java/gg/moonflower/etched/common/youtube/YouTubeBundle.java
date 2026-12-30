package gg.moonflower.etched.common.youtube;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** The installed JAR selects playback mode. No server packet or synced setting can opt a client in. */
public final class YouTubeBundle {
    private static final String ROOT = "/META-INF/etched-youtube/";
    private static final boolean LOCAL_CLIENT = YouTubeBundle.class.getResource(ROOT + "local-client") != null;
    private static final List<String> TOOLS = List.of("yt-dlp", "deno", "ffmpeg");
    private static YouTubeTools ready;

    private YouTubeBundle() {}

    public static boolean localClient() {
        return LOCAL_CLIENT;
    }

    static String platform(String osName, String architecture) throws IOException {
        String os = osName.toLowerCase(Locale.ROOT);
        String arch = switch (architecture.toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64" -> "x64";
            case "aarch64", "arm64" -> "arm64";
            default -> throw new IOException("Unsupported YouTube architecture " + architecture);
        };
        if (os.startsWith("windows") && arch.equals("x64")) return "windows-x64";
        if (os.equals("linux")) return "linux-" + arch;
        if (os.startsWith("mac") || os.equals("darwin")) return "macos-" + arch;
        throw new IOException("Unsupported YouTube platform " + osName + " " + arch);
    }

    /** Called on a media worker. One installation per JVM, with on-disk verification after each restart. */
    static synchronized YouTubeTools load(Path gameDirectory) throws IOException {
        if (ready != null) return ready;
        String platform = platform(System.getProperty("os.name"), System.getProperty("os.arch"));
        String root = ROOT + platform + "/";
        var hashes = new Properties();
        try (InputStream manifest = resource(root + "sha256.properties")) {
            hashes.load(manifest);
        }
        Path directory = gameDirectory.resolve("re-etched/youtube").resolve(platform);
        Files.createDirectories(directory);
        for (String name : TOOLS) {
            Path target = directory.resolve(YouTubeTools.executable(name));
            String expected = hashes.getProperty(name);
            if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && Files.isExecutable(target)
                    && digest(target).equals(expected)) continue;
            try (InputStream source = resource(root + name)) {
                install(source, target, expected);
            }
        }
        ready = YouTubeTools.in(directory);
        return ready;
    }

    private static InputStream resource(String name) throws IOException {
        var stream = YouTubeBundle.class.getResourceAsStream(name);
        if (stream == null) throw new IOException("Missing bundled tools for " + name + ". Check the installed JAR");
        return stream;
    }

    static void install(InputStream source, Path target, String expected) throws IOException {
        Path staging = Files.createTempFile(target.getParent(), ".install-", ".tmp");
        try {
            Files.copy(source, staging, StandardCopyOption.REPLACE_EXISTING);
            if (!digest(staging).equals(expected)) throw new IOException("YouTube tool checksum mismatch");
            if (staging.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(staging, PosixFilePermissions.fromString("rwx------"));
            }
            Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            if (!Files.isExecutable(target)) throw new IOException("This installation does not allow executable media tools");
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    private static String digest(Path file) throws IOException {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            try (var stream = new DigestInputStream(Files.newInputStream(file), hash)) {
                stream.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(hash.digest());
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }
}
