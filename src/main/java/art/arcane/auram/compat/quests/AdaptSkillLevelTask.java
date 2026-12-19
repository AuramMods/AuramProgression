package art.arcane.auram.compat.quests;

import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.adapt.AuramAdapt;
import art.arcane.auram.compat.adapt.AuramSkills;
import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftblibrary.config.StringConfig;
import dev.ftb.mods.ftblibrary.util.TooltipList;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.AbstractBooleanTask;
import dev.ftb.mods.ftbquests.quest.task.TaskType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;

final class AdaptSkillLevelTask extends AbstractBooleanTask {
    private static final int MAX_REQUIREMENTS = 32;
    private List<String> entries = List.of();
    private List<Requirement> requirements = List.of();

    AdaptSkillLevelTask(long id, Quest quest) {
        super(id, quest);
    }

    @Override
    public TaskType getType() {
        return AdaptQuestTypes.skillLevel;
    }

    @Override
    public int autoSubmitOnPlayerTick() {
        return 20;
    }

    @Override
    public boolean checkOnLogin() {
        return true;
    }

    @Override
    public boolean canSubmit(TeamData data, ServerPlayer player) {
        if (requirements.isEmpty() || !data.canStartTasks(getQuest())) return false;
        var profile = AuramAdapt.profile(player);
        if (profile == null) return false;
        for (Requirement requirement : requirements) {
            var line = profile.skill(requirement.skill());
            if (!line.isAvailable() || !AuramSkills.permits(profile, requirement.skill())
                    || line.level() < requirement.level()) return false;
        }
        return true;
    }

    @Override
    public void writeData(CompoundTag tag) {
        super.writeData(tag);
        var list = new ListTag();
        for (String entry : entries) list.add(StringTag.valueOf(entry));
        tag.put("requirements", list);
    }

    @Override
    public void readData(CompoundTag tag) {
        super.readData(tag);
        var list = tag.getList("requirements", Tag.TAG_STRING);
        List<String> raw = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) raw.add(list.getString(i));
        setRequirements(raw);
    }

    @Override
    public void writeNetData(FriendlyByteBuf buf) {
        super.writeNetData(buf);
        buf.writeCollection(entries, FriendlyByteBuf::writeUtf);
    }

    @Override
    public void readNetData(FriendlyByteBuf buf) {
        super.readNetData(buf);
        setRequirements(buf.readList(FriendlyByteBuf::readUtf));
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void fillConfigGroup(ConfigGroup config) {
        super.fillConfigGroup(config);
        config.addList("requirements", entries, new StringConfig(), this::setRequirements, "")
                .setNameKey("auram.quest.adapt.requirements");
    }

    @Override
    public Component getAltTitle() {
        return Component.translatable("auram.quest.adapt.levels");
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void addMouseOverText(TooltipList tooltip, TeamData data) {
        super.addMouseOverText(tooltip, data);
        for (Requirement requirement : requirements) {
            tooltip.add(Component.translatable("auram.quest.adapt.required_level",
                    requirement.skill().toString(), requirement.level()));
        }
    }

    private void setRequirements(List<String> raw) {
        entries = List.copyOf(raw);
        requirements = List.of();
        if (raw.size() > MAX_REQUIREMENTS) return;
        List<Requirement> parsed = new ArrayList<>(raw.size());
        for (String entry : raw) {
            int split = entry.lastIndexOf('=');
            if (split <= 0 || entry.indexOf(':') <= 0) return;
            Id skill = Id.tryParse(entry.substring(0, split).trim());
            if (skill == null) return;
            int level;
            try {
                level = Integer.parseInt(entry.substring(split + 1).trim());
            } catch (NumberFormatException ignored) {
                return;
            }
            if (level <= 0) return;
            parsed.add(new Requirement(skill, level));
        }
        requirements = List.copyOf(parsed);
    }

    private record Requirement(Id skill, int level) {}
}
