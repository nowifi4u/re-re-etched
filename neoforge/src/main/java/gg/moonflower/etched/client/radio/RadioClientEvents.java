package gg.moonflower.etched.client.radio;

import gg.moonflower.etched.client.RemoteRecordPlayback;
import gg.moonflower.etched.client.radio.source.YouTubeInputStream;
import gg.moonflower.etched.common.youtube.YouTubeCheck;
import gg.moonflower.etched.neoforge.Etched;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(value = Dist.CLIENT, modid = "etched")
public final class RadioClientEvents {
    private static final YouTubeCheck CHECK = new YouTubeCheck(true);

    private RadioClientEvents() {
    }

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("etchedclient")
                .then(CHECK.command(Etched.CLIENT_YOUTUBE::settings, source -> Minecraft.getInstance())));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        YouTubeInputStream.tickLocal();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CHECK.cancel();
        YouTubeInputStream.clear();
        RemoteRecordPlayback.clear();
        RadioPlaybackManager.getInstance().clearAll();
        RadioClientRuntime.getInstance().logout();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            YouTubeInputStream.clear();
            RemoteRecordPlayback.clear();
            RadioClientRuntime.getInstance().clearPendingStations();
            RadioPlaybackManager.getInstance().clearAll();
        }
    }

    @SubscribeEvent
    public static void onGameShuttingDown(GameShuttingDownEvent event) {
        CHECK.cancel();
        YouTubeInputStream.clear();
        RemoteRecordPlayback.clear();
        RecordStreamLoader.getInstance().shutdown();
        RadioPlaybackManager.getInstance().shutdown();
        RadioClientRuntime.getInstance().logout();
    }
}
