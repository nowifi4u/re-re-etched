package gg.moonflower.etched.common.youtube;

import com.electronwill.nightconfig.core.CommentedConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class YouTubeConfigTest {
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
