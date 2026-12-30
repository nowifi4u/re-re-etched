package gg.moonflower.etched.neoforge;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.concurrent.ConcurrentCommentedConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;

/** Only reload this mod's active server file, including a world-specific override if present. */
public final class ServerConfigReload {
    private ServerConfigReload() {}

    public static int execute(CommandSourceStack source) {
        try {
            var file = Etched.serverConfig();
            var spec = (ModConfigSpec) file.getSpec();
            var candidate = new TomlParser().parse(Files.readString(file.getFullPath()));
            var errors = new ArrayList<String>();
            // Normalize comments in the temporary copy. Reject any corrections to actual values.
            spec.correct(candidate, (action, path, before, after) -> errors.add(String.join(".", path)));
            if (!errors.isEmpty()) {
                source.sendFailure(Component.literal("Invalid or missing setting in " + file.getFileName()
                        + " at " + errors.getFirst() + ". Reload cancelled."));
                return 0;
            }

            var live = file.getLoadedConfig().config();
            if (live instanceof ConcurrentCommentedConfig concurrent) {
                concurrent.bulkCommentedUpdate(target -> { replace(target, candidate); });
            } else {
                replace(live, candidate);
            }
            spec.afterReload();
            var settings = Etched.YOUTUBE.settings();
            source.sendSuccess(() -> Component.literal("Reloaded " + file.getFileName() + ". YouTube "
                    + (settings.enabled() ? settings.quality() : "disabled") + ". Existing streams keep their settings."), true);
            return 1;
        } catch (IOException | RuntimeException error) {
            source.sendFailure(Component.literal("Could not reload etched-server.toml. Check the TOML syntax and file permissions."));
            return 0;
        }
    }

    private static void replace(CommentedConfig live, CommentedConfig candidate) {
        live.putAll(candidate);
        live.putAllComments(candidate);
    }
}
