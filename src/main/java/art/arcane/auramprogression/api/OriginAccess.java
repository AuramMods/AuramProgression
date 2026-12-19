package art.arcane.auramprogression.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

public final class OriginAccess {
    public static final ResourceLocation JADE_HINT = ResourceLocation.fromNamespaceAndPath("auram", "aristocrat_tool_hint");
    private static volatile Predicate<Level> suspended = level -> false;
    private static volatile BooleanSupplier toolHints = () -> false;
    private static volatile Function<ServerPlayer, ResourceLocation> selection = player -> null;

    private OriginAccess() {}

    public static void bind(Predicate<Level> zero, BooleanSupplier hints, Function<ServerPlayer, ResourceLocation> origin) {
        suspended = zero;
        toolHints = hints;
        selection = origin;
    }

    public static boolean contains(Level level) { return suspended.test(level); }
    public static boolean aristocratToolHints() { return toolHints.getAsBoolean(); }
    public static ResourceLocation selected(ServerPlayer player) { return selection.apply(player); }
}
