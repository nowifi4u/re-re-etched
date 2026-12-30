package gg.moonflower.etched.client.radio.source;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class YandexMusicLocalizationTest {
    @Test void settingsTooltipsAndPlaybackErrorsAreTranslated() throws Exception {
        for (String locale : List.of("en_us", "ru_ru", "uk_ua")) {
            try (var stream = getClass().getResourceAsStream("/assets/etched/lang/" + locale + ".json")) {
                assertNotNull(stream, locale);
                var translations = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                for (String key : List.of("etched.configuration.Yandex Music", "etched.configuration.Yandex Music.button",
                        "etched.configuration.Yandex Music.tooltip", "etched.configuration.useYandexOAuth",
                        "etched.configuration.useYandexOAuth.tooltip", "sound_source.etched.yandex_music",
                        "screen.etched.radio.error.yandex_region", "screen.etched.radio.error.yandex_auth",
                        "screen.etched.radio.error.yandex_unavailable", "screen.etched.etching_table.error.yandex_region")) {
                    assertNotNull(translations.get(key), locale + " " + key);
                    assertFalse(translations.get(key).getAsString().isBlank(), locale + " " + key);
                }
            }
        }
    }
}
