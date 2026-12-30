package gg.moonflower.etched.smoke;

import java.io.IOException;
import java.io.UncheckedIOException;

final class YandexMusicFixture {
    static final String ALBUM = "https://music.yandex.ru/album/27";

    static void album() throws IOException {
        SoundCloudRadioFixture.text("/albums/27/with-tracks", "application/json", """
                {"result":{"title":"Pair","artists":[{"name":"Duo"}],"volumes":[
                [{"id":41,"title":"Start","artists":[{"name":"A"}],"albums":[{"id":27}]}],
                [{"id":"42","title":"Finish","artists":[{"name":"B"}],"albums":[{"id":27}]}]]}}
                """);
    }

    static void serveRadio() {
        try {
            album();
            for (int id : new int[]{41, 42}) {
                SoundCloudRadioFixture.text("/tracks/" + id + "/download-info", "application/json", """
                        {"result":[{"codec":"mp3","bitrateInKbps":128,"downloadInfoUrl":"https://fixture.yandex.net/%d.xml"}]}
                        """.formatted(id));
                SoundCloudRadioFixture.text("/" + id + ".xml", "application/xml", """
                        <download-info><host>fixture.yandex.net</host><path>/%d.mp3</path><ts>123</ts><s>fixture</s></download-info>
                        """.formatted(id));
                SoundCloudRadioFixture.file("/" + id + ".mp3", "audio/mpeg", "/audio/stereo-long.mp3");
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }
}
