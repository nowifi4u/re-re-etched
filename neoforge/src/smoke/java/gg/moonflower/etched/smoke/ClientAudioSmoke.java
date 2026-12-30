package gg.moonflower.etched.smoke;

import com.mojang.blaze3d.audio.Channel;
import gg.moonflower.etched.client.radio.RecordStreamLoader;
import gg.moonflower.etched.common.youtube.YouTubeBundle;
import gg.moonflower.etched.common.youtube.YouTubeLink;
import gg.moonflower.etched.client.radio.stream.RadioAacAudioStream;
import gg.moonflower.etched.client.radio.stream.RadioAudioStream;
import gg.moonflower.etched.client.radio.stream.RadioMp3AudioStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;

@EventBusSubscriber(modid = "etched_smoke", value = Dist.CLIENT)
public final class ClientAudioSmoke {
    private static final String ONLINE_ID = System.getenv("YOUTUBE_TEST_ID");
    private static final String MUSIC_FILE = System.getenv("ETCHED_TEST_MP3");
    private static SampleSound current;
    private static boolean finished;
    private static long deadline;

    @SubscribeEvent
    public static void onStreamingSource(PlayStreamingSourceEvent event) {
        if (!(event.getSound() instanceof SampleSound sample)) return;
        try {
            var channel = event.getChannel();
            if (!channel.playing()) throw new AssertionError("OpenAL did not play " + sample.file);
            if (sample.file.equals("underrun")) {
                awaitDrain(channel);
                channel.updateStream();
                if (!channel.playing()) throw new AssertionError("OpenAL discarded the radio with fresh PCM queued");
                awaitDrain(channel);
                channel.updateStream();
                if (!channel.stopped()) throw new AssertionError("Radio resumed after EOF");
            } else if (sample.file.equals("underrun-stop")) {
                channel.stop();
                channel.updateStream();
                if (!channel.stopped()) throw new AssertionError("A stopped radio resumed");
            }
            sample.playingSince = System.nanoTime();
            sample.check.complete(null);
        } catch (Throwable failure) {
            sample.check.completeExceptionally(failure);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws IOException {
        Minecraft client = Minecraft.getInstance();
        if (!MultiplayerSmoke.ROLE.isEmpty() || Boolean.getBoolean("etched.smoke.tableClient") || finished || !(client.screen instanceof TitleScreen) || client.getOverlay() != null) return;
        if (current == null) {
            if (!AlbumModelSmoke.checkPackReloads(client)) return;
            YouTubeClientSmoke.check(client);
            DiscModelSmoke.run(client);
            start(client, "mono.mp3");
        } else if (current.check.isDone()) {
            if (current.load != null) {
                if (current.check.isCompletedExceptionally()) {
                    current.load.close();
                    YouTubeClientSmoke.stopMusic();
                    System.err.println("FAIL Could not play " + current.file + ". See the client log for the playback error.");
                    finished = true;
                    client.stop();
                    return;
                }
                int seconds = current.file.equals("music") ? 8 : 2;
                if (!client.getSoundManager().isActive(current)) throw new AssertionError(current.file + " stopped too soon");
                if (System.nanoTime() < current.playingSince + TimeUnit.SECONDS.toNanos(seconds)) return;
            }
            current.check.join();
            client.getSoundManager().stop(current);
            if (current.load != null) current.load.close();
            YouTubeClientSmoke.stopMusic();
            if (current.file.equals("mono.mp3")) {
                start(client, "tone.aac");
            } else if (current.file.equals("tone.aac")) {
                start(client, "underrun");
            } else if (current.file.equals("underrun")) {
                start(client, "underrun-stop");
            } else if (current.file.equals("underrun-stop") && MUSIC_FILE != null) {
                start(client, "music");
            } else if (!current.file.equals("youtube") && ONLINE_ID != null) {
                if (!YouTubeBundle.localClient()) throw new AssertionError("Online check requires a local client JAR");
                start(client, "youtube");
            } else {
                InstalledJarSmoke.pass("client configuration screen and playback route verified; album models before, during and after resource pack override; label editors, models and tints; blank and six disc models/tints; MP3 and AAC-LC on playing OpenAL channels; drained radio channel resumed its final PCM, respected EOF and explicit stop"
                        + (MUSIC_FILE != null ? "; loopback music via record loader played on OpenAL for eight seconds" : "")
                        + (ONLINE_ID != null ? "; YouTube via record loader played on OpenAL for two seconds" : ""));
                finished = true;
                client.stop();
            }
        } else if (System.nanoTime() > deadline) {
            throw new IllegalStateException("SoundEngine did not play " + current.file);
        }
    }

    // The sound executor owns this channel. Withhold its tick until OpenAL has
    // consumed all queued buffers, then run the same update as ChannelAccess.
    private static void awaitDrain(Channel channel) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!channel.stopped()) {
            if (System.nanoTime() > until) throw new AssertionError("OpenAL did not drain");
            Thread.sleep(5);
        }
    }

    private static final class ShortRadioStream implements RadioAudioStream {
        private final CompletableFuture<Termination> end = new CompletableFuture<>();
        private int reads;

        public AudioFormat getFormat() { return new AudioFormat(8000, 16, 1, true, false); }

        public ByteBuffer read(int size) {
            // Four initial 25 ms buffers, then a 350 ms tail in the first refill.
            if (++reads <= 4) return ByteBuffer.allocateDirect(400);
            if (reads == 5) return ByteBuffer.allocateDirect(5600);
            end.complete(new Termination(TerminalState.EOF, null));
            return ByteBuffer.allocateDirect(0);
        }

        public CompletableFuture<Termination> termination() { return end; }

        public void close() { end.complete(new Termination(TerminalState.CLOSED, null)); }
    }

    private static void start(Minecraft client, String file) {
        current = new SampleSound(file);
        deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(file.equals("youtube") ? 90 : 20);
        client.getSoundManager().play(current);
    }

    // The vanilla menu-music event requests a streaming channel. Supply our local sample.
    private static final class SampleSound extends AbstractSoundInstance {
        private final String file;
        private final CompletableFuture<Void> check = new CompletableFuture<>();
        private RecordStreamLoader.Load load;
        private long playingSince;

        SampleSound(String file) {
            super(SoundEvents.MUSIC_MENU.value(), SoundSource.MASTER, SoundInstance.createUnseededRandom());
            this.file = file;
            relative = true;
            attenuation = Attenuation.NONE;
        }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean looping) {
            if (file.equals("youtube") || file.equals("music")) {
                String url;
                try {
                    url = file.equals("music") ? YouTubeClientSmoke.serveMusic(MUSIC_FILE)
                            : new YouTubeLink(ONLINE_ID, false).page().toString();
                } catch (IOException failure) {
                    check.completeExceptionally(failure);
                    return CompletableFuture.failedFuture(failure);
                }
                load = RecordStreamLoader.getInstance().open(url, true);
                return load.stream().<AudioStream>thenApply(audio -> {
                    if (!load.transfer(audio)) throw new IllegalStateException("Could not hand audio to OpenAL");
                    return audio;
                }).whenComplete((audio, failure) -> {
                    if (failure != null) check.completeExceptionally(failure);
                });
            }
            if (file.startsWith("underrun")) return CompletableFuture.completedFuture(new ShortRadioStream());
            InputStream input = Objects.requireNonNull(ClientAudioSmoke.class.getResourceAsStream("/audio/" + file));
            try {
                return CompletableFuture.completedFuture(file.endsWith(".mp3")
                        ? new RadioMp3AudioStream(input) : new RadioAacAudioStream(input));
            } catch (IOException e) {
                return CompletableFuture.failedFuture(e);
            }
        }
    }
}
