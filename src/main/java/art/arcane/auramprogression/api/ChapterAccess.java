package art.arcane.auramprogression.api;

import dev.ftb.mods.ftbquests.quest.reward.Reward;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Function;

public final class ChapterAccess {
    private static volatile Function<String, ResourceLocation> chapter = filename -> null;
    private static volatile Function<Connection, ResourceLocation> selection = connection -> null;
    private static volatile RewardPolicy rewards = (player, filename, reward) -> true;

    private ChapterAccess() {}

    public static void bind(Function<String, ResourceLocation> origin, Function<Connection, ResourceLocation> selected,
                            RewardPolicy permits) {
        chapter = origin;
        selection = selected;
        rewards = permits;
    }

    public static ResourceLocation originForChapter(String filename) { return chapter.apply(filename); }
    public static ResourceLocation selected(Connection connection) { return selection.apply(connection); }
    public static boolean permitsChapterReward(ServerPlayer player, String filename, Reward reward) {
        return rewards.permits(player, filename, reward);
    }

    @FunctionalInterface
    public interface RewardPolicy {
        boolean permits(ServerPlayer player, String filename, Reward reward);
    }
}
