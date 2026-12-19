package art.arcane.auram.compat.dimensions;

import dev.architectury.event.EventResult;
import dev.ftb.mods.ftbquests.events.ObjectCompletedEvent;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.event.PlayerChangedTeamEvent;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Treat completed Twilight Forest Journal milestones as native progression for each eligible teammate. */
final class TwilightQuestProgress {
    private static final Map<String, List<String>> UNLOCKS = Map.of(
            "naga", List.of("progress_naga"),
            "lich", List.of("progress_lich"),
            "minoshroom", List.of("progress_labyrinth"),
            "hydra", List.of("progress_hydra"),
            "knights", List.of("progress_trophy_pedestal", "progress_knights"),
            "ur_ghast", List.of("progress_ur_ghast"),
            "alpha_yeti", List.of("progress_yeti"),
            "snow_queen", List.of("progress_glacier"),
            "highlands", List.of("progress_merge", "progress_troll", "progression_end")
    );
    private static final String PROOF_PREFIX = "dimensions/nightowl/";

    private TwilightQuestProgress() {}

    static void register() {
        ObjectCompletedEvent.QUEST.register(event -> {
            Quest quest = event.getQuest();
            if (DimensionSkill.forChapter(quest.getChapter().getFilename()) == DimensionSkill.NIGHTOWL) {
                for (ServerPlayer player : event.getOnlineMembers()) {
                    if (DimensionProgress.hasArrived(player, DimensionSkill.NIGHTOWL.level)) unlock(player, quest);
                }
            }
            return EventResult.pass();
        });
        TeamEvent.PLAYER_CHANGED.register(TwilightQuestProgress::teamChanged);
    }

    private static void teamChanged(PlayerChangedTeamEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player == null) return;
        var server = player.server;
        // FTB Quests applies the team's saved quest data in its own listener.
        server.tell(new TickTask(server.getTickCount(), () -> {
            var file = ServerQuestFile.INSTANCE;
            if (file == null || server.getPlayerList().getPlayer(player.getUUID()) != player) return;
            for (ServerPlayer member : file.getOrCreateTeamData(player).getOnlineMembers()) {
                DimensionMilestoneTask.queueClaimableAdaptRewards(member, DimensionSkill.NIGHTOWL);
            }
        }));
    }

    static void unlock(ServerPlayer player, Quest quest) {
        if (player instanceof FakePlayer) return;
        for (var task : quest.getTasksAsList()) {
            if (!(task instanceof DimensionMilestoneTask milestone)) continue;
            var proof = milestone.milestoneId();
            if (proof == null || !proof.getNamespace().equals("auram") || !proof.getPath().startsWith(PROOF_PREFIX)) continue;
            var unlocks = UNLOCKS.get(proof.getPath().substring(PROOF_PREFIX.length()));
            if (unlocks == null) continue;
            for (String nativeId : unlocks) award(player, nativeId);
        }
    }

    private static void award(ServerPlayer player, String path) {
        var advancement = player.server.getAdvancements().getAdvancement(
                ResourceLocation.fromNamespaceAndPath("twilightforest", path));
        if (advancement == null) return;
        var advancements = player.getAdvancements();
        var progress = advancements.getOrStartProgress(advancement);
        if (progress.isDone()) return;

        // Preserve observed criteria and fill just the missing requirement groups.
        for (String[] group : advancement.getRequirements()) {
            if (group.length > 0 && Arrays.stream(group).noneMatch(name -> {
                var criterion = progress.getCriterion(name);
                return criterion != null && criterion.isDone();
            })) {
                advancements.award(advancement, group[0]);
            }
        }
    }
}
