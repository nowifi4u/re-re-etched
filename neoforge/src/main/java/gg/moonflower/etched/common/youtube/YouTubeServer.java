package gg.moonflower.etched.common.youtube;

import gg.moonflower.etched.neoforge.Etched;
import gg.moonflower.etched.neoforge.ServerConfigReload;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

@EventBusSubscriber(modid = "etched")
public final class YouTubeServer {
    private static YouTubeRelay relay;
    private static final AtomicBoolean CHECKING = new AtomicBoolean();

    private YouTubeServer() {}

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("etched").requires(source -> source.hasPermission(2))
                .then(Commands.literal("reload").executes(context -> ServerConfigReload.execute(context.getSource())))
                .then(Commands.literal("youtubecheck").executes(context -> {
                    var source = context.getSource();
                    if (!CHECKING.compareAndSet(false, true)) {
                        source.sendFailure(Component.literal("A YouTube tool check is already running."));
                        return 0;
                    }
                    var settings = Etched.YOUTUBE.settings();
                    source.sendSuccess(() -> Component.literal("YouTube " + (settings.enabled() ? "enabled" : "disabled")
                            + ". " + settings.quality() + ". Checking local tools..."), false);
                    Thread.ofVirtual().name("Etched YouTube check").start(() -> {
                        try {
                            YouTubeBundle.load(FMLPaths.GAMEDIR.get()).check();
                            source.getServer().execute(() -> source.sendSuccess(() -> Component.literal(
                                    "yt-dlp, Deno and FFmpeg passed. YouTube network access was not tested."), false));
                        } catch (IOException | RuntimeException | InterruptedException error) {
                            source.getServer().execute(() -> source.sendFailure(Component.literal(
                                    "YouTube tool check failed: " + error.getMessage())));
                        } finally {
                            CHECKING.set(false);
                        }
                    });
                    return 1;
                })));
    }

    static void handle(ServerPlayer player, YouTubePackets.Request request) {
        if (relay == null) {
            MinecraftServer server = player.server;
            relay = new YouTubeRelay(Etched.YOUTUBE::settings, (video, settings) -> {
                if (Etched.YOUTUBE.logPlayback())
                    com.mojang.logging.LogUtils.getLogger().info("Starting YouTube server relay at {}", settings.quality());
                return new YouTubeFeed(video, settings);
            }, (id, reply) -> {
                ServerPlayer target = server.getPlayerList().getPlayer(id);
                if (target != null) PacketDistributor.sendToPlayer(target, reply);
            });
        }
        relay.request(player.getUUID(), request);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (relay != null) relay.tick();
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (relay != null && event.getEntity() instanceof ServerPlayer player) relay.disconnect(player.getUUID());
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        if (relay != null) relay.close();
        relay = null;
    }
}
