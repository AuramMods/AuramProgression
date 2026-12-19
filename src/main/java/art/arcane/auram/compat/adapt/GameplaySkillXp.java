package art.arcane.auram.compat.adapt;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.player.PlayerSection;
import art.arcane.adapt.api.player.SkillProgress;
import art.arcane.adapt.api.xp.XpAward;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Server-side XP policy for successful, personally attributed content-mod actions. */
public final class GameplaySkillXp {
    private static final long WINDOW_MILLIS = 300_000L;
    private static PlayerSection<History> history;

    private GameplaySkillXp() {}

    static void register(ContentRegistrar registrar) {
        history = registrar.playerSection("gameplay_skill_xp", History.class, History::new);
    }

    public static boolean eligible(ServerPlayer player) {
        return player != null && player.server.isSameThread() && !(player instanceof FakePlayer)
                && !player.isSpectator() && !player.isCreative();
    }

    public static void award(ServerPlayer player, ResourceLocation skill, String activity, long amount) {
        var progress = progress(profile(player), skill);
        if (progress != null && amount > 0) pay(progress, skill, activity, amount);
    }

    public static void repeated(ServerPlayer player, ResourceLocation skill, String activity, int amount, int windowLimit) {
        var profile = profile(player);
        var progress = progress(profile, skill);
        if (progress == null || history == null || amount <= 0 || windowLimit <= 0) return;

        String key = skill + "/" + activity;
        var state = profile.section(history);
        long bucket = System.currentTimeMillis() / WINDOW_MILLIS;
        Window window = state.repeat.get(key);
        if (window == null || window.bucket != bucket) {
            window = new Window();
            window.bucket = bucket;
            state.repeat.put(key, window);
        }
        int payout = Math.min(amount, windowLimit - window.paid);
        if (payout <= 0) return;
        pay(progress, skill, activity, payout);
        window.paid += payout;
        profile.requestSave();
    }

    public static void first(ServerPlayer player, ResourceLocation skill, String activity, String milestone, int amount) {
        var profile = profile(player);
        var progress = progress(profile, skill);
        if (progress == null || history == null || amount <= 0) return;

        var state = profile.section(history);
        if (!state.first.add(skill + "/" + activity + "/" + milestone)) return;
        pay(progress, skill, activity, amount);
        profile.requestSave();
    }

    private static PlayerProfile profile(ServerPlayer player) {
        return eligible(player) ? AuramAdapt.profile(player) : null;
    }

    private static SkillProgress progress(PlayerProfile profile, ResourceLocation skill) {
        if (profile == null) return null;
        Id id = Id.parse(skill.toString());
        var progress = profile.skill(id);
        return progress.isAvailable() ? progress : null;
    }

    private static void pay(SkillProgress progress, ResourceLocation skill, String activity, long amount) {
        progress.award(XpAward.gameplay(amount, "auram:" + skill.getPath() + "/" + activity));
    }

    private static final class History {
        private final Map<String, Window> repeat = new HashMap<>();
        private final Set<String> first = new HashSet<>();
    }

    private static final class Window {
        private long bucket;
        private int paid;
    }
}
