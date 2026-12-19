package art.arcane.auram.compat.quests;

import dev.ftb.mods.ftblibrary.icon.ItemIcon;
import dev.ftb.mods.ftbquests.quest.reward.RewardType;
import dev.ftb.mods.ftbquests.quest.reward.RewardTypes;
import dev.ftb.mods.ftbquests.quest.task.TaskType;
import dev.ftb.mods.ftbquests.quest.task.TaskTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

public final class AdaptQuestTypes {
    static TaskType skillLevel;
    static RewardType skillXp;
    static RewardType knowledge;
    static RewardType power;

    private AdaptQuestTypes() {}

    public static void register() {
        AdaptQuestAutoClaim.register();
        skillLevel = TaskTypes.register(id("adapt_skill_level"), AdaptSkillLevelTask::new,
                () -> ItemIcon.getItemIcon(Items.BOOK));
        skillXp = RewardTypes.register(id(AdaptQuestReward.Kind.XP.path), AdaptQuestReward.SkillXp::new,
                () -> ItemIcon.getItemIcon(Items.EXPERIENCE_BOTTLE));
        knowledge = RewardTypes.register(id(AdaptQuestReward.Kind.KNOWLEDGE.path), AdaptQuestReward.Knowledge::new,
                () -> ItemIcon.getItemIcon(Items.ENCHANTED_BOOK));
        power = RewardTypes.register(id(AdaptQuestReward.Kind.POWER.path), AdaptQuestReward.Power::new,
                () -> ItemIcon.getItemIcon(Items.NETHER_STAR));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("auram", path);
    }
}
