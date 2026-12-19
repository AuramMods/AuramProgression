package art.arcane.auram.compat.dimensions;

import art.arcane.auram.compat.quests.AdaptQuestAutoClaim;
import art.arcane.auram.compat.quests.AdaptQuestReward;
import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftblibrary.icon.ItemIcon;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.reward.RewardClaimType;
import dev.ftb.mods.ftbquests.quest.task.AbstractBooleanTask;
import dev.ftb.mods.ftbquests.quest.task.TaskType;
import dev.ftb.mods.ftbquests.quest.task.TaskTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public final class DimensionMilestoneTask extends AbstractBooleanTask {
    private static final long DIMENSIONS_GROUP = 0x7AD1000000000000L;
    private static TaskType type;
    private String milestone = "";

    private DimensionMilestoneTask(long id, Quest quest) {
        super(id, quest);
    }

    public static void register() {
        type = TaskTypes.register(ResourceLocation.fromNamespaceAndPath("auram", "dimension_milestone"),
                DimensionMilestoneTask::new, () -> ItemIcon.getItemIcon(Items.COMPASS));
        if (DimensionSkill.NIGHTOWL.available()) TwilightQuestProgress.register();
    }

    static void queueClaimableAdaptRewards(ServerPlayer player) {
        queueClaimableAdaptRewards(player, null);
    }

    static void queueClaimableAdaptRewards(ServerPlayer player, DimensionSkill onlyRealm) {
        var file = ServerQuestFile.INSTANCE;
        if (file == null) return;
        var group = file.getChapterGroup(DIMENSIONS_GROUP);
        if (group.isDefaultGroup()) return;
        var team = file.getOrCreateTeamData(player);
        for (var chapter : group.getChapters()) {
            DimensionSkill realm = DimensionSkill.forChapter(chapter.getFilename());
            if (realm == null || (onlyRealm != null && realm != onlyRealm)
                    || !DimensionProgress.hasArrived(player, realm.level)) continue;
            for (var quest : chapter.getQuests()) {
                if (!team.isCompleted(quest)) continue;
                if (realm == DimensionSkill.NIGHTOWL) TwilightQuestProgress.unlock(player, quest);
                for (var reward : quest.getRewards()) {
                    if (reward instanceof AdaptQuestReward adapt
                            && team.getClaimType(player.getUUID(), reward) == RewardClaimType.CAN_CLAIM) {
                        AdaptQuestAutoClaim.defer(player, adapt);
                    }
                }
            }
        }
    }

    ResourceLocation milestoneId() {
        return milestone.isEmpty() ? null : ResourceLocation.tryParse(milestone);
    }

    @Override
    public TaskType getType() {
        return type;
    }

    @Override
    public Component getAltTitle() {
        DimensionSkill realm = DimensionSkill.forChapter(getQuestChapter().getFilename());
        if (milestone.isEmpty() && realm != null) {
            return Component.translatable("auram.quest.dimension.arrival", realm.name);
        }
        return Component.translatable("auram.quest.dimension.milestone");
    }

    @Override
    public int autoSubmitOnPlayerTick() {
        return 40;
    }

    @Override
    public boolean checkOnLogin() {
        return true;
    }

    @Override
    public boolean canSubmit(TeamData data, ServerPlayer player) {
        DimensionSkill realm = DimensionSkill.forChapter(getQuestChapter().getFilename());
        if (realm == null || !DimensionProgress.hasArrived(player, realm.level) || !data.canStartTasks(getQuest())) {
            return false;
        }
        if (milestone.isEmpty()) return true;
        ResourceLocation proof = milestoneId();
        return proof != null && DimensionProgress.completed(player, proof);
    }

    @Override
    public void writeData(CompoundTag tag) {
        super.writeData(tag);
        tag.putString("milestone", milestone);
    }

    @Override
    public void readData(CompoundTag tag) {
        super.readData(tag);
        milestone = tag.getString("milestone");
    }

    @Override
    public void writeNetData(FriendlyByteBuf buf) {
        super.writeNetData(buf);
        buf.writeUtf(milestone);
    }

    @Override
    public void readNetData(FriendlyByteBuf buf) {
        super.readNetData(buf);
        milestone = buf.readUtf();
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void fillConfigGroup(ConfigGroup config) {
        super.fillConfigGroup(config);
        config.addString("milestone", milestone, value -> milestone = value, "");
    }
}
