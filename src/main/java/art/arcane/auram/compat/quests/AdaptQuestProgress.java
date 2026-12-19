package art.arcane.auram.compat.quests;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.player.PlayerSection;
import art.arcane.adapt.api.policy.AdaptPolicies;

import java.util.HashSet;
import java.util.Set;

public final class AdaptQuestProgress {
    private static volatile PlayerSection<Rewards> section;
    private static AdaptPolicies.Registration powerBonus;

    private AdaptQuestProgress() {}

    public static synchronized void register(ContentRegistrar registrar) {
        section = registrar.playerSection("quest_rewards", Rewards.class, Rewards::new);
        if (powerBonus != null) powerBonus.remove();
        powerBonus = AdaptPolicies.powerBonus(section, rewards -> rewards.power);
    }

    static Rewards rewards(PlayerProfile profile) {
        var active = section;
        return active == null ? null : profile.section(active);
    }

    private static int addPower(int capacity, int bonus) {
        return (int) Math.min(Integer.MAX_VALUE, (long) capacity + bonus);
    }

    static final class Rewards {
        private final Set<Long> claimed = new HashSet<>();
        private volatile int power;

        boolean hasClaimed(long rewardId) {
            return claimed.contains(rewardId);
        }

        void record(long rewardId, int powerBonus) {
            if (claimed.add(rewardId)) power = addPower(power, powerBonus);
        }
    }
}
