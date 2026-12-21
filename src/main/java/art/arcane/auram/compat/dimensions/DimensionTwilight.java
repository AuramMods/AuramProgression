package art.arcane.auram.compat.dimensions;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.lang.reflect.Method;

final class DimensionTwilight {
    private static final Checks CHECKS = resolve();
    private record Checks(Method enforced, Method safe, Method earned) {}

    private DimensionTwilight() {}

    private static Checks resolve() {
        try {
            return new Checks(Class.forName("twilightforest.util.LandmarkUtil").getMethod("isProgressionEnforced", Level.class),
                    Class.forName("twilightforest.init.custom.Restrictions").getMethod("isBiomeSafeFor", Biome.class, Entity.class),
                    Class.forName("twilightforest.world.components.structures.util.ProgressionStructure")
                            .getMethod("doesPlayerHaveRequiredAdvancements", Player.class));
        } catch (ReflectiveOperationException failure) {
            LogUtils.getLogger().warn("Cannot verify Twilight Forest progression", failure);
            return null;
        }
    }

    static boolean allows(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        if (CHECKS == null) return false;
        try {
            if (!(boolean) CHECKS.enforced.invoke(null, level)) return true;
            if (!(boolean) CHECKS.safe.invoke(null, level.getBiome(pos).value(), player)) return false;
            var cache = level.getChunkSource();
            var chunk = cache.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return false;
            for (var entry : chunk.getAllReferences().entrySet()) {
                var structure = entry.getKey();
                if (!CHECKS.earned.getDeclaringClass().isInstance(structure) || (boolean) CHECKS.earned.invoke(structure, player)) continue;
                for (long ref : entry.getValue()) {
                    var startChunk = cache.getChunkNow(ChunkPos.getX(ref), ChunkPos.getZ(ref));
                    if (startChunk == null) return false;
                    var start = startChunk.getStartForStructure(structure);
                    if (start != null && start.isValid() && start.getBoundingBox().isInside(pos)) return false;
                }
            }
            return true;
        } catch (ReflectiveOperationException failure) {
            return false;
        }
    }
}
