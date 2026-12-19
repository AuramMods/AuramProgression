package art.arcane.auramprogression.api;

import art.arcane.adapt.api.addon.ContentRegistrar;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

public record Family(String id, int order, List<String> requiredMods, Class<?> owner, boolean enablesAssets,
                     Runnable install, Consumer<ContentRegistrar> content, Runnable quests,
                     Consumer<ServerPlayer> discover, BiPredicate<ServerPlayer, String> proof) {
    public static final Consumer<ServerPlayer> NO_DISCOVERY = player -> {};
    public static final BiPredicate<ServerPlayer, String> NO_PROOF = (player, proof) -> false;

    public Family {
        if (!id.matches("auram:[a-z0-9_.-]+")) throw new IllegalArgumentException(id);
        requiredMods = List.copyOf(requiredMods);
    }
}
