package gg.moonflower.etched.common.youtube;

import com.electronwill.nightconfig.core.CommentedConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class YouTubeConfigTest {
    @Test
    void fillsOnlyMissingKeysForUsersUpgradingFromAnEarlierYouTubeBuild() {
        for (boolean client : new boolean[]{true, false}) {
            var builder = new ModConfigSpec.Builder();
            new YouTubeConfig(builder, client);
            var spec = builder.build();
            var config = CommentedConfig.inMemory();
            String prefix = client ? "YouTube.Local." : "YouTube.";
            config.set("YouTube.enabled", false);
            config.set(prefix + "bitrateKbps", 192);
            config.set(prefix + "stereo", false);
            spec.correct(config);
            assertTrue(spec.isCorrect(config));
            assertEquals(Boolean.FALSE, config.get("YouTube.enabled"));
            assertEquals(Boolean.TRUE, config.get("YouTube.logPlayback"));
            assertEquals(192, config.getInt(prefix + "bitrateKbps"));
            assertEquals(Boolean.FALSE, config.get(prefix + "stereo"));
            assertEquals(44100, config.getInt(prefix + "sampleRateHz"));
            spec.correct(config, (action, path, before, after) -> fail("Repeated migration changed " + path));
        }
    }

    @Test
    void clientKeepsLocalQualitySeparateFromRelayAndServerLimits() {
        var builder = new ModConfigSpec.Builder();
        new YouTubeConfig(builder, true);
        var spec = builder.build();
        var config = CommentedConfig.inMemory();
        spec.correct(config);
        assertEquals(Boolean.TRUE, config.get("YouTube.enabled"));
        assertEquals(Boolean.TRUE, config.get("YouTube.logPlayback"));
        assertEquals(2, config.getInt("YouTube.Local.maxStreams"));
        assertEquals(128, config.getInt("YouTube.Local.bitrateKbps"));
        assertFalse(config.contains("YouTube.Local.maxListeners"));
        assertFalse(config.contains("YouTube.Local.maxPerPlayer"));
        config.set("YouTube.enabled", false);
        config.set("YouTube.logPlayback", false);
        config.set("YouTube.Local.bitrateKbps", 256);
        assertTrue(spec.isCorrect(config));
        config.set("YouTube.Local.sampleRateHz", 100);
        assertFalse(spec.isCorrect(config));
    }

    @Test
    void populatesMissingSettingsOnUpgradeAndValidatesQuality() {
        var builder = new ModConfigSpec.Builder();
        new YouTubeConfig(builder);
        var spec = builder.build();
        var config = CommentedConfig.inMemory();
        spec.correct(config);
        assertTrue(spec.isCorrect(config));
        assertEquals(128, config.getInt("YouTube.bitrateKbps"));
        assertEquals(44100, config.getInt("YouTube.sampleRateHz"));
        config.set("YouTube.bitrateKbps", 192);
        config.set("YouTube.sampleRateHz", 48000);
        assertTrue(spec.isCorrect(config));
        config.set("YouTube.bitrateKbps", 97);
        assertFalse(spec.isCorrect(config));
        spec.correct(config);
        assertEquals(128, config.getInt("YouTube.bitrateKbps"));
        assertEquals(48000, config.getInt("YouTube.sampleRateHz"));
    }
}
