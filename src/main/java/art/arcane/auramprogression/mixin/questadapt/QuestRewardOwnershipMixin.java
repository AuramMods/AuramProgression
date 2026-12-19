package art.arcane.auramprogression.mixin.questadapt;

import art.arcane.auram.compat.quests.PersonalQuestReward;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Reward.class, remap = false)
public abstract class QuestRewardOwnershipMixin {
    @ModifyReturnValue(method = "isTeamReward", at = @At("RETURN"), require = 1)
    private boolean auram$usePersonalClaim(boolean teamReward) {
        return teamReward && !((Object) this instanceof PersonalQuestReward);
    }
}
