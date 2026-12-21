package art.arcane.auramprogression.visibility;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Predicate;

final class VaporSight {
    private static final MethodHandle SAMPLE = findSampler();

    private VaporSight() {}

    private static MethodHandle findSampler() {
        if (!ModList.get().isLoaded("auramatmos")) return null;
        try {
            return MethodHandles.publicLookup().findStatic(Class.forName("art.arcane.auram.vapor.Vapor"), "smoky",
                    MethodType.methodType(boolean.class, ServerLevel.class, Vec3.class, Vec3.class, Predicate.class));
        } catch (ReflectiveOperationException failure) {
            LogUtils.getLogger().warn("Second Sight needs AuramAtmos with server Vapor sampling", failure);
            return null;
        }
    }

    static boolean intersects(ServerLevel level, Vec3 from, Vec3 to, Predicate<Vec3> cleared) {
        if (SAMPLE == null) return false;
        try {
            return (boolean) SAMPLE.invokeExact(level, from, to, cleared);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Could not sample Vapor", failure);
        }
    }
}
