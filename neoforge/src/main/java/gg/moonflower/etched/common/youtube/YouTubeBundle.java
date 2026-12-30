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
import java.util.Properties;

/** Only the server distribution contains this resource tree. No runtime installer or downloads. */
final class YouTubeBundle {
    private static final String ROOT = "/META-INF/etched-youtube/linux-x64/";
    private static final List<String> TOOLS = List.of("yt-dlp", "deno", "ffmpeg");
    private static YouTubeTools ready;

    private YouTubeBundle() {}

    /** Called on a media worker. One installation per JVM, with on-disk verification after each restart. */
    static synchronized YouTubeTools load(Path gameDirectory) throws IOException {
        if (ready != null) return ready;
        String arch = System.getProperty("os.arch");
        if (!"Linux".equals(System.getProperty("os.name")) || !("amd64".equals(arch) || "x86_64".equals(arch))) {
            throw new IOException("The bundled YouTube server tools require Linux x64");
        }
        var hashes = new Properties();
        try (InputStream manifest = resource("sha256.properties")) {
            hashes.load(manifest);
        }
        Path directory = gameDirectory.resolve("re-etched/youtube/linux-x64");
        Files.createDirectories(directory);
        for (String name : TOOLS) {
            Path target = directory.resolve(name);
            String expected = hashes.getProperty(name);
            if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && Files.isExecutable(target)
                    && digest(target).equals(expected)) continue;
            try (InputStream source = resource(name)) {
                install(source, target, expected);
            }
        }
        ready = YouTubeTools.in(directory);
        return ready;
    }

    private static InputStream resource(String name) throws IOException {
        var stream = YouTubeBundle.class.getResourceAsStream(ROOT + name);
        if (stream == null) throw new IOException("Missing YouTube tools. Install the server JAR on the host");
        return stream;
    }

    static void install(InputStream source, Path target, String expected) throws IOException {
        Path staging = Files.createTempFile(target.getParent(), ".install-", ".tmp");
        try {
            Files.copy(source, staging, StandardCopyOption.REPLACE_EXISTING);
            if (!digest(staging).equals(expected)) throw new IOException("YouTube tool checksum mismatch");
            Files.setPosixFilePermissions(staging, PosixFilePermissions.fromString("rwx------"));
            if (!Files.isExecutable(staging)) throw new IOException("The host does not allow executable media tools");
            Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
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
