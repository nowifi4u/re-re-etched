package gg.moonflower.etched.smoke;

import com.sun.net.httpserver.HttpServer;
import gg.moonflower.etched.client.radio.RadioCancellation;
import gg.moonflower.etched.client.radio.source.RadioResolveContext;
import gg.moonflower.etched.client.radio.source.RadioSourceException;
import gg.moonflower.etched.common.youtube.YouTubeBundle;
import gg.moonflower.etched.neoforge.Etched;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.ClientCommandHandler;
import net.neoforged.neoforge.client.ClientCommandSourceStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.function.Supplier;

/** Edit and save the installed mod's actual NeoForge screen, then open a source with no connection. */
final class YouTubeClientSmoke {
    private static HttpServer fixture;
    private static boolean previousPolicy;
    private static boolean diagnosticStarted;
    private static String diagnosticResult;

    static boolean checkCommand(Minecraft game, String role) {
        var commands = ClientCommandHandler.getDispatcher();
        if (commands == null) return false;
        if (commands.findNode(java.util.List.of("etchedclient", "youtubecheck", "online")) == null)
            throw new AssertionError("Missing client diagnostics");
        boolean local = YouTubeBundle.localClient();
        boolean online = "online".equals(System.getenv("ETCHED_TEST_YOUTUBE_CHECK")) && role.equals("B");
        if (local && System.getenv("ETCHED_TEST_YOUTUBE_CHECK") == null) return true;
        if (!diagnosticStarted) {
            diagnosticStarted = true;
            var player = game.player;
            var source = new ClientCommandSourceStack(player, player.position(), player.getRotationVector(), 0,
                    player.getName().getString(), player.getDisplayName(), player) {
                @Override public void sendSuccess(Supplier<Component> message, boolean broadcast) {
                    super.sendSuccess(message, broadcast);
                    String text = message.get().getString();
                    if (text.contains("check passed")) diagnosticResult = text;
                }

                @Override public void sendFailure(Component message) {
                    super.sendFailure(message);
                    diagnosticResult = message.getString();
                }
            };
            try {
                String command = "etchedclient youtubecheck" + (online || !local ? " online" : "");
                if (commands.execute(command, source) != (local ? 1 : 0))
                    throw new AssertionError("Wrong result for " + command);
                if (local && commands.execute(command, ClientCommandHandler.getSource()) != 0)
                    throw new AssertionError("Overlapping client check was accepted");
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) {
                throw new AssertionError(error);
            }
        }
        if (diagnosticResult == null) return false;
        if (!local ? !diagnosticResult.contains("server relay")
                : online ? !diagnosticResult.contains("passed online") && !diagnosticResult.contains("BOT_CHECK")
                : !diagnosticResult.contains("passed offline"))
            throw new AssertionError(diagnosticResult);
        return true;
    }

    /** Optional authorized music fixture. Only the test process permits this loopback URL. */
    static String serveMusic(String file) throws IOException {
        byte[] mp3 = Files.readAllBytes(Path.of(file));
        fixture = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fixture.createContext("/original.mp3", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Type", "audio/mpeg");
                exchange.sendResponseHeaders(200, mp3.length);
                exchange.getResponseBody().write(mp3);
            }
        });
        fixture.start();
        previousPolicy = Etched.ALLOW_PRIVATE_NETWORK_STATIONS.get();
        Etched.ALLOW_PRIVATE_NETWORK_STATIONS.set(true);
        return "http://127.0.0.1:" + fixture.getAddress().getPort() + "/original.mp3";
    }

    static void stopMusic() {
        if (fixture == null) return;
        fixture.stop(0);
        fixture = null;
        Etched.ALLOW_PRIVATE_NETWORK_STATIONS.set(previousPolicy);
    }

    static void check(Minecraft game) throws IOException {
        var before = Etched.CLIENT_YOUTUBE.settings();
        int bitrate = before.bitrateKbps() == 192 ? 128 : 192;
        setBitrate(game, bitrate);
        if (Etched.CLIENT_YOUTUBE.settings().bitrateKbps() != bitrate)
            throw new AssertionError("In-game bitrate change did not take effect");
        setBitrate(game, before.bitrateKbps());
        if (!Etched.CLIENT_YOUTUBE.settings().equals(before)) throw new AssertionError("Quality restore failed");

        if (game.getConnection() != null) throw new AssertionError("Expected the title screen");
        var context = RadioResolveContext.createDefault(new RadioCancellation());
        var program = RadioResolveContext.createResolver(false).resolveProgram(
                URI.create("https://music.youtube.com/watch?v=A0_B1-C2d3e"), context);
        // No read here. Neither a real media process nor a packet should be started.
        try (var source = program.openTrack(0, context)) {
            if (!YouTubeBundle.localClient()) throw new AssertionError("Relay client opened without a server");
        } catch (RadioSourceException error) {
            if (YouTubeBundle.localClient()) throw error;
        }
    }

    private static void setBitrate(Minecraft game, int bitrate) {
        var container = ModList.get().getModContainerById("etched").orElseThrow();
        var factory = IConfigScreenFactory.getForMod(container.getModInfo()).orElseThrow();
        var parent = game.screen;
        game.setScreen(factory.createScreen(container, parent));
        rows(game).flatMap(row -> row.children().stream()).filter(Button.class::isInstance)
                .map(Button.class::cast).filter(button -> button.active).findFirst().orElseThrow().onPress();
        widget(game, "YouTube", Button.class).onPress();
        widget(game, "Local", Button.class).onPress();
        widget(game, "bitrateKbps", EditBox.class).setValue(Integer.toString(bitrate));
        for (int i = 0; i < 4 && game.screen != parent; i++) game.screen.onClose();
        if (game.screen != parent) throw new AssertionError("Could not close the client configuration");
    }

    private static Stream<ContainerEventHandler> rows(Minecraft game) {
        return game.screen.children().stream().filter(child -> child instanceof AbstractSelectionList<?>)
                .flatMap(child -> ((ContainerEventHandler) child).children().stream())
                .map(ContainerEventHandler.class::cast);
    }

    private static <T extends GuiEventListener> T widget(Minecraft game, String key, Class<T> type) {
        String name = Component.translatable("etched.configuration." + key).getString();
        return rows(game).filter(row -> row.children().stream().anyMatch(child ->
                        child instanceof StringWidget text && text.getMessage().getString().contains(name)))
                .flatMap(row -> row.children().stream()).filter(type::isInstance).map(type::cast)
                .findFirst().orElseThrow(() -> new AssertionError("Missing client setting " + key));
    }
}
