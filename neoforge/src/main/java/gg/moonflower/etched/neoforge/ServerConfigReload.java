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
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private ServerConfigReload() {}

    public static int execute(CommandSourceStack source) {
        var file = Etched.serverConfig();
        try {
            var spec = (ModConfigSpec) file.getSpec();
            var candidate = new TomlParser().parse(Files.readString(file.getFullPath()));
            var errors = new ArrayList<String>();
            // Normalize comments in the temporary copy. Reject any corrections to actual values.
            spec.correct(candidate, (action, path, before, after) -> errors.add(String.join(".", path)));
            if (!errors.isEmpty()) {
                LOGGER.warn("Rejected reload of {} due to invalid or missing settings", file.getFileName());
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
            String message = "Reloaded " + file.getFileName() + ". YouTube " + Etched.YOUTUBE.summary()
                    + ". Existing streams keep their settings.";
            LOGGER.info(message);
            source.sendSuccess(() -> Component.literal(message), true);
            return 1;
        } catch (IOException | RuntimeException error) {
            LOGGER.warn("Could not reload {} ({})", file.getFileName(), error.getClass().getSimpleName());
            source.sendFailure(Component.literal("Could not reload " + file.getFileName() + ". Check the TOML syntax and file permissions."));
            return 0;
        }
    }

    private static void replace(CommentedConfig live, CommentedConfig candidate) {
        live.putAll(candidate);
        live.putAllComments(candidate);
    }
}
