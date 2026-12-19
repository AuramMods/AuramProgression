package art.arcane.auramprogression.mixin.questadapt;

import art.arcane.auram.compat.dimensions.DimensionProgress;
import art.arcane.auram.compat.quests.AdaptQuestAutoClaim;
import art.arcane.auram.compat.quests.AdaptQuestReward;
import art.arcane.auram.compat.quests.PersonalQuestReward;
import art.arcane.auramprogression.api.ChapterAccess;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TeamData.class, remap = false)
public abstract class QuestRewardClaimMixin {
    @Inject(method = "claimReward(Lnet/minecraft/server/level/ServerPlayer;"
            + "Ldev/ftb/mods/ftbquests/quest/reward/Reward;ZJ)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void auram$keepUnavailableAdaptRewardUnclaimed(ServerPlayer player, Reward reward, boolean notify,
                                                            long time, CallbackInfo callback) {
        var chapter = reward.getQuest() == null ? null : reward.getQuestChapter();
        if (chapter != null && (!DimensionProgress.permitsChapterReward(player, chapter.getFilename())
                || !ChapterAccess.permitsChapterReward(player, chapter.getFilename(), reward))) {
            if (reward instanceof AdaptQuestReward adaptReward) AdaptQuestAutoClaim.defer(player, adaptReward);
            callback.cancel();
            return;
        }
        if (!(reward instanceof PersonalQuestReward personal)) return;
        TeamData team = (TeamData) (Object) this;
        if (team.isRewardClaimed(player.getUUID(), reward) || personal.canClaim(player, notify)) return;
        if (reward instanceof AdaptQuestReward adaptReward) AdaptQuestAutoClaim.defer(player, adaptReward);
        callback.cancel();
    }
}
