package gg.moonflower.etched.smoke;

import gg.moonflower.etched.common.youtube.YouTubeBundle;
import gg.moonflower.etched.neoforge.Etched;
import gg.moonflower.etched.neoforge.ServerConfigReload;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;
import net.neoforged.fml.ModList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.JukeboxSongs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod("etched_smoke")
public final class InstalledJarSmoke {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("etched_smoke");
    static final DeferredItem<Item> SAMPLE_DISC = ITEMS.registerSimpleItem("records/sample", new Item.Properties().jukeboxPlayable(JukeboxSongs.CAT));

    private static boolean waitingForSavedWorld;

    public InstalledJarSmoke(IEventBus bus) {
        ITEMS.register(bus);
        NeoForge.EVENT_BUS.addListener(InstalledJarSmoke::serverStarted);
        NeoForge.EVENT_BUS.addListener(InstalledJarSmoke::checkSavedWorld);
        NeoForge.EVENT_BUS.addListener(TableWorldSmoke::preparePlayer);
    }

    private static Path installedJar() throws IOException {
        Path jar = ModList.get().getModFileById("etched").getFile().getFilePath().toRealPath();
        if (!Files.isRegularFile(jar) || !jar.getParent().equals(Path.of("mods").toRealPath())) {
            throw new IllegalStateException("Expected installed Re-Etched JAR, got " + jar);
        }
        return jar;
    }

    static void pass(String evidence) throws IOException {
        Path jar = installedJar();
        String name = jar.getFileName().toString();
        boolean local = name.contains("-youtube-local-");
        if (local != YouTubeBundle.localClient()) throw new IllegalStateException("Wrong playback mode for " + name);
        String marker = local ? "-youtube-local-" : "-youtube-server-";
        String root = "META-INF/etched-youtube/";
        if (name.contains(marker)) {
            String platform = name.substring(name.indexOf(marker) + marker.length(), name.length() - 4);
            for (String file : new String[]{"sha256.properties", "yt-dlp", "deno", "ffmpeg"}) {
                try (var stream = YouTubeBundle.class.getResourceAsStream("/" + root + platform + "/" + file)) {
                    if (stream == null || stream.read() < 0)
                        throw new IllegalStateException("Missing " + platform + " media tool " + file);
                }
            }
        } else try (var zip = new ZipFile(jar.toFile())) {
            if (zip.stream().anyMatch(entry -> entry.getName().startsWith(root)))
                throw new IllegalStateException("Unexpected bundled tools in " + name);
        }
        Files.writeString(Path.of("result.txt"), "PASS " + jar.getFileName() + " " + evidence + "\n");
    }

    private static void serverStarted(ServerStartedEvent event) {
        if (!event.getServer().isDedicatedServer() || !MultiplayerSmoke.ROLE.isEmpty()) return;
        if (Boolean.getBoolean("etched.smoke.tableReopen")) {
            var chunk = new ChunkPos(AlbumJukeboxWorldSmoke.POS);
            event.getServer().overworld().setChunkForced(chunk.x, chunk.z, true);
            waitingForSavedWorld = true;
            return;
        }
        try {
            boolean reopen = Boolean.getBoolean("etched.smoke.reopen");
            if (event.getServer().getCommands().getDispatcher().findNode(java.util.List.of("etched", "youtubecheck", "online")) == null)
                throw new IllegalStateException("Missing YouTube diagnostics command");
            if (!reopen) {
                checkConfigReload(event.getServer());
                checkServerTools(event.getServer());
            }
            DiscWorldSmoke.run(event.getServer().overworld(), reopen);
            TableWorldSmoke.craftAndPlace(event.getServer().overworld(), reopen);
            BardWorldSmoke.run(event.getServer().overworld());
            BardHouseSmoke.run(event.getServer().overworld());
            if (!reopen) MinecartWorldSmoke.run(event.getServer().overworld());
            if (reopen) RadioWorldSmoke.reopen(event.getServer().overworld());
            else RadioWorldSmoke.craftAndPlace(event.getServer().overworld());
            if (reopen) AlbumJukeboxWorldSmoke.checkSaved(event.getServer().overworld());
            else AlbumJukeboxWorldSmoke.craftAndFill(event.getServer().overworld());
            pass(reopen ? "restored stopped and redstone-suppressed radios and verified signal removal; restored paused boombox and extracted its decorated cover with both discs; restored album jukebox slots and comparator; restored discs, labels and clones; extracted both album records after restart; nine-disc limit, inventory codec, bulk return and both grindstone results passed"
                    : "crafted and placed radios, checked redstone and manual stop; crafted boombox, inserted and extracted records in both inventory directions, paused and stored a filled cover; crafted, placed and filled album jukebox; crafted labels, disc copies and album cover; inserted two distinct recordings; reset artwork in both grindstone slots");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            event.getServer().halt(false);
        }
    }

    private static void checkServerTools(MinecraftServer server) throws IOException {
        if (!installedJar().getFileName().toString().contains("-youtube-server-")) return;
        // Other hosts can inspect the bundle but cannot execute an x64 Windows or Linux binary.
        String os = System.getProperty("os.name");
        if (!(os.startsWith("Windows") || os.equals("Linux")) || !System.getProperty("os.arch").matches("amd64|x86_64")) return;
        var result = new CompletableFuture<String>();
        var console = server.createCommandSourceStack().withSource(new CommandSource() {
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
            @Override public void sendSystemMessage(Component message) {
                String text = message.getString();
                if (text.startsWith("YouTube server check ")) result.complete(text);
            }
        });
        try {
            if (server.getCommands().getDispatcher().execute("etched youtubecheck", console) != 1)
                throw new AssertionError("Server tool check did not start");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) {
            throw new IOException(error);
        }
        result.orTimeout(75, TimeUnit.SECONDS);
        server.managedBlock(result::isDone);
        if (!result.join().contains("passed offline")) throw new AssertionError(result.join());
    }

    private static void checkConfigReload(MinecraftServer server) throws IOException {
        var dispatcher = server.getCommands().getDispatcher();
        var source = server.createCommandSourceStack();
        Path path = Etched.serverConfig().getFullPath();
        String backup = Files.readString(path);
        var before = Etched.YOUTUBE.settings();
        var modified = backup.replace("bitrateKbps = " + before.bitrateKbps(), "bitrateKbps = 96")
                .replace("sampleRateHz = " + before.sampleRateHz(), "sampleRateHz = 48000")
                .replace("stereo = " + before.stereo(), "stereo = false");
        try {
            if (dispatcher.getRoot().getChild("etched").canUse(source.withPermission(0)))
                throw new AssertionError("Non-operator can access server diagnostics or reload settings");
            Files.writeString(path, modified.replace("enabled = true", "enabled = false"));
            if (dispatcher.execute("etched reload", source) != 1 || Etched.YOUTUBE.enabled()
                    || dispatcher.execute("etched youtubecheck online", source) != 0)
                throw new AssertionError("Disabled YouTube allowed a network check");
            Files.writeString(path, modified);
            if (dispatcher.execute("etched reload", source) != 1) throw new AssertionError("Server reload failed");
            var changed = Etched.YOUTUBE.settings();
            if (changed.bitrateKbps() != 96 || changed.sampleRateHz() != 48000 || changed.stereo())
                throw new AssertionError("Unexpected YouTube quality " + changed.quality());
            Files.writeString(path, modified.replace("bitrateKbps = 96", "bitrateKbps = 97"));
            if (dispatcher.execute("etched reload", source) != 0 || !Etched.YOUTUBE.settings().equals(changed))
                throw new AssertionError("Invalid quality replaced the live server configuration");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IOException(e);
        } finally {
            Files.writeString(path, backup);
            if (ServerConfigReload.execute(source) != 1 || !Etched.YOUTUBE.settings().equals(before))
                throw new AssertionError("Failed to restore server configuration");
        }
    }

    private static void checkSavedWorld(ServerTickEvent.Post event) {
        if (!waitingForSavedWorld) return;
        var level = event.getServer().overworld();
        var pos = AlbumJukeboxWorldSmoke.POS;
        // A loaded block is available before its chunk starts tracking dropped items.
        if (!level.areEntitiesLoaded(ChunkPos.asLong(pos)) || !level.isPositionEntityTicking(pos)) return;
        waitingForSavedWorld = false;
        try {
            RadioWorldSmoke.checkSaved(level, RadioWorldSmoke.SECOND);
            TableWorldSmoke.checkSavedRecording(level);
            for (var recording : TableWorldSmoke.Recording.values()) {
                if (recording != TableWorldSmoke.Recording.LOCAL) TableWorldSmoke.checkRemoteDisc(level, recording);
            }
            TableWorldSmoke.checkSavedMultiTrackDisc(level);
            AlbumMenuWorldSmoke.checkSaved(level);
            BoomboxWorldSmoke.checkMenuWorld(level);
            AlbumMenuWorldSmoke.checkEnabledMode(level);
            AlbumJukeboxWorldSmoke.breakAndCheckDrops(level);
            pass("restored the updated stopped station and powered radio; restored the paused menu-edited boombox, checked enabled-mode controls; broke restored album jukebox and verified every drop; restored table recording, ejected multi-track disc, and album menu contents and artwork from client world");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            var chunk = new ChunkPos(pos);
            level.setChunkForced(chunk.x, chunk.z, false);
            event.getServer().halt(false);
        }
    }
}
