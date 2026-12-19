package art.arcane.auram.compat.quests;

import art.arcane.auram.compat.adapt.AuramAdapt;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.reward.RewardAutoClaim;
import dev.ftb.mods.ftbquests.quest.reward.RewardClaimType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Retries only the Adapt rewards that FTB Quests already tried to collect. */
public final class AdaptQuestAutoClaim {
    private static final Map<UUID, Set<Long>> PENDING = new HashMap<>();

    private AdaptQuestAutoClaim() {}

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(AdaptQuestAutoClaim::tick);
        MinecraftForge.EVENT_BUS.addListener(AdaptQuestAutoClaim::logout);
        MinecraftForge.EVENT_BUS.addListener(AdaptQuestAutoClaim::stop);
    }

    public static void defer(ServerPlayer player, AdaptQuestReward reward) {
        if (player instanceof FakePlayer || reward.getAutoClaimType() == RewardAutoClaim.DISABLED) return;
        PENDING.computeIfAbsent(player.getUUID(), ignored -> new LinkedHashSet<>()).add(reward.getId());
    }

    private static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.tickCount % 20 != 0 || PENDING.isEmpty()) return;
        var pending = PENDING.get(player.getUUID());
        var file = ServerQuestFile.INSTANCE;
        if (pending == null || file == null || AuramAdapt.profile(player) == null) return;
        var team = file.getOrCreateTeamData(player);
        if (team.isLocked()) return;

        for (long id : List.copyOf(pending)) {
            if (!(file.getReward(id) instanceof AdaptQuestReward reward)
                    || reward.getAutoClaimType() == RewardAutoClaim.DISABLED
                    || team.getClaimType(player.getUUID(), reward) != RewardClaimType.CAN_CLAIM) {
                pending.remove(id);
            } else if (!team.isRewardBlocked(reward) && reward.canClaim(player, false)) {
                pending.remove(id);
                team.claimReward(player, reward, reward.getAutoClaimType() == RewardAutoClaim.ENABLED);
            }
        }

        if (pending.isEmpty()) PENDING.remove(player.getUUID());
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) PENDING.remove(player.getUUID());
    }

    private static void stop(ServerStoppedEvent event) {
        PENDING.clear();
    }
}
