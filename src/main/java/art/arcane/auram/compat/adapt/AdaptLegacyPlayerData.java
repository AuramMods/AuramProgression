package art.arcane.auram.compat.adapt;

import com.mojang.logging.LogUtils;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Earlier AuramCore builds saved Adapt profiles in {@code <world>/data/adapt/players}. Adapt keeps them in
 * {@code <world>/adapt}, so this moves them there before Adapt starts, while Adapt can still convert them.
 */
public final class AdaptLegacyPlayerData {
    private static final Logger LOG = LogUtils.getLogger();

    private AdaptLegacyPlayerData() {}

    public static void install() {
        MinecraftForge.EVENT_BUS.addListener((ServerAboutToStartEvent event) -> {
            Path world = event.getServer().getWorldPath(LevelResource.ROOT);
            try {
                migrate(world.resolve("data").resolve("adapt").resolve("players"), world.resolve("adapt"));
            } catch (IOException failure) {
                LOG.error("Could not move Auram's earlier Adapt player data into {}", world.resolve("adapt"), failure);
            }
        });
    }

    /** Returns the number of files moved. A world whose Adapt store was already chosen is left as it is. */
    static int migrate(Path legacy, Path storage) throws IOException {
        if (!Files.isDirectory(legacy)) return 0;
        if (Files.exists(storage.resolve("store"))) {
            LOG.warn("Adapt player data in {} predates this world's Adapt store and was not imported; "
                    + "Adapt now reads {}", legacy, storage);
            return 0;
        }
        Path players = Files.createDirectories(storage.resolve("players"));
        int moved = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(legacy)) {
            for (Path file : files) {
                if (!Files.isRegularFile(file)) continue;
                // AuramCore redirected every profile write here, so this copy is the current one.
                Files.move(file, players.resolve(file.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
                moved++;
            }
        }
        try (DirectoryStream<Path> rest = Files.newDirectoryStream(legacy)) {
            if (!rest.iterator().hasNext()) Files.delete(legacy);
        }
        if (moved > 0) LOG.info("Moved {} Adapt player files from {} to {}", moved, legacy, players);
        return moved;
    }
}
