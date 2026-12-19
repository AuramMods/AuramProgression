package art.arcane.auram.compat.quests;

import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.xp.XpAward;
import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.adapt.AuramAdapt;
import art.arcane.auram.compat.adapt.AuramSkills;
import art.arcane.auram.compat.dimensions.DimensionProgress;
import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftblibrary.icon.Icon;
import dev.ftb.mods.ftblibrary.icon.ItemIcon;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import dev.ftb.mods.ftbquests.quest.reward.RewardType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.List;
import java.util.UUID;

public abstract class AdaptQuestReward extends Reward implements PersonalQuestReward {
    enum Kind {
        XP("adapt_skill_xp"),
        KNOWLEDGE("adapt_knowledge"),
        POWER("adapt_power");

        final String path;

        Kind(String path) {
            this.path = path;
        }
    }

    private String skill = "";
    private int amount = 1;

    private AdaptQuestReward(long id, Quest quest) {
        super(id, quest);
    }

    abstract Kind kind();

    @Override
    public final RewardType getType() {
        // FTB's constructor queries the type before this reward's fields are initialized.
        return switch (kind()) {
            case XP -> AdaptQuestTypes.skillXp;
            case KNOWLEDGE -> AdaptQuestTypes.knowledge;
            case POWER -> AdaptQuestTypes.power;
        };
    }

    @Override
    public void writeData(CompoundTag tag) {
        super.writeData(tag);
        tag.putInt("amount", amount);
        if (kind() != Kind.POWER) tag.putString("skill", skill);
    }

    @Override
    public void readData(CompoundTag tag) {
        super.readData(tag);
        amount = tag.getInt("amount");
        if (kind() != Kind.POWER) skill = tag.getString("skill");
    }

    @Override
    public void writeNetData(FriendlyByteBuf buf) {
        super.writeNetData(buf);
        buf.writeVarInt(amount);
        if (kind() != Kind.POWER) buf.writeUtf(skill);
    }

    @Override
    public void readNetData(FriendlyByteBuf buf) {
        super.readNetData(buf);
        amount = buf.readVarInt();
        if (kind() != Kind.POWER) skill = buf.readUtf();
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void fillConfigGroup(ConfigGroup config) {
        super.fillConfigGroup(config);
        config.getValues().removeIf(value -> "team".equals(value.id));
        config.addInt("amount", amount, value -> amount = value, 1, 1, Integer.MAX_VALUE)
                .setNameKey("auram.quest.adapt.amount");
        if (kind() != Kind.POWER) {
            config.addString("skill", skill, value -> skill = value, "")
                    .setNameKey("auram.quest.adapt.skill");
        }
    }

    @Override
    public Component getAltTitle() {
        String key = "auram.quest.reward." + kind().path;
        if (kind() == Kind.POWER) return Component.translatable(key, amount);
        return Component.translatable(key, amount, AuramSkills.displayName(skill).orElse(skill));
    }

    @Override
    public Icon getAltIcon() {
        if (kind() == Kind.POWER) return super.getAltIcon();
        return AuramSkills.itemIcon(skill)
                .flatMap(BuiltInRegistries.ITEM::getOptional)
                .<Icon>map(ItemIcon::getItemIcon)
                .orElseGet(super::getAltIcon);
    }

    @Override
    public boolean canClaim(ServerPlayer player, boolean notify) {
        var profile = AuramAdapt.profile(player);
        if (profile == null) return unavailable(player, notify, "auram.quest.adapt.waiting");
        var rewards = AdaptQuestProgress.rewards(profile);
        if (rewards == null) return unavailable(player, notify, "auram.quest.adapt.waiting");
        if (rewards.hasClaimed(id)) return true;
        Id target = kind() == Kind.POWER ? null : skillId(profile);
        if (amount <= 0 || (kind() != Kind.POWER && target == null)) {
            return unavailable(player, notify, "auram.quest.adapt.invalid_reward");
        }
        if (kind() != Kind.POWER && !canReceiveSkillReward(player, profile, target)) {
            return unavailable(player, notify, "auram.quest.adapt.unassigned");
        }
        return true;
    }

    @Override
    public void claim(ServerPlayer player, boolean notify) {
        var profile = AuramAdapt.profile(player);
        if (profile == null || amount <= 0) return;
        var rewards = AdaptQuestProgress.rewards(profile);
        if (rewards == null || rewards.hasClaimed(id)) return;

        Kind kind = kind();
        if (kind != Kind.POWER) {
            Id target = skillId(profile);
            if (target == null || !canReceiveSkillReward(player, profile, target)) return;
            var line = profile.skill(target);
            if (kind == Kind.XP) line.award(XpAward.of(amount).from("quest:" + Long.toUnsignedString(id, 16)));
            else line.addKnowledge(amount);
        }

        rewards.record(id, kind == Kind.POWER ? amount : 0);
        profile.requestSave();
        if (notify && kind == Kind.POWER) player.sendSystemMessage(getAltTitle());
    }

    private boolean canReceiveSkillReward(ServerPlayer player, PlayerProfile profile, Id target) {
        return DimensionProgress.permitsSkillReward(player, target)
                && (kind() == Kind.XP || AuramSkills.permits(profile, target));
    }

    @Override
    public boolean automatedClaimPre(BlockEntity block, List<ItemStack> items, RandomSource random,
                                     UUID owner, ServerPlayer player) {
        // The reward collector can claim without a live player profile.
        return false;
    }

    private Id skillId(PlayerProfile profile) {
        Id id = skill.indexOf(':') > 0 ? Id.tryParse(skill) : null;
        return id != null && profile.skill(id).isAvailable() ? id : null;
    }

    private static boolean unavailable(ServerPlayer player, boolean notify, String key) {
        if (notify) player.displayClientMessage(Component.translatable(key), true);
        return false;
    }

    static final class SkillXp extends AdaptQuestReward {
        SkillXp(long id, Quest quest) {
            super(id, quest);
        }

        @Override
        Kind kind() {
            return Kind.XP;
        }
    }

    static final class Knowledge extends AdaptQuestReward {
        Knowledge(long id, Quest quest) {
            super(id, quest);
        }

        @Override
        Kind kind() {
            return Kind.KNOWLEDGE;
        }
    }

    static final class Power extends AdaptQuestReward {
        Power(long id, Quest quest) {
            super(id, quest);
        }

        @Override
        Kind kind() {
            return Kind.POWER;
        }
    }
}
