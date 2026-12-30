package gg.moonflower.etched.common.youtube;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = "etched")
public final class YouTubeServer {
    private static YouTubeRelay relay;

    private YouTubeServer() {}

    static void handle(ServerPlayer player, YouTubePackets.Request request) {
        if (relay == null) {
            MinecraftServer server = player.server;
            relay = new YouTubeRelay(YouTubeFeed::new, (id, reply) -> {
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
