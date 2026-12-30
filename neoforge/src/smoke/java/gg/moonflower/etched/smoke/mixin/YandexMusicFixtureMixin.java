package gg.moonflower.etched.smoke.mixin;

import gg.moonflower.etched.smoke.SoundCloudRadioFixture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.net.URI;

/** The smoke JAR sends all Yandex requests to the same loopback listener as the other provider fixtures. */
@Mixin(targets = "gg.moonflower.etched.client.radio.source.YandexMusicApi", remap = false)
abstract class YandexMusicFixtureMixin {
    @ModifyVariable(method = "request", at = @At("HEAD"), argsOnly = true)
    private static URI localApi(URI uri) {
        String path = uri.getPath();
        if (path.startsWith("/get-mp3/")) path = path.substring(path.lastIndexOf('/'));
        return URI.create(SoundCloudRadioFixture.localUrl(path));
    }
}
