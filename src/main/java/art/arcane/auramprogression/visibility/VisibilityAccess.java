package art.arcane.auramprogression.visibility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.auram.compat.adapt.AuramAdapt;
import art.arcane.auram.compat.adapt.AuramSkills;
import art.arcane.auram.compat.adapt.GameplaySkillXp;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;

public final class VisibilityAccess {
    private VisibilityAccess() {}

    public static int rank(ServerPlayer player, Id skill, Id id) {
        if (!GameplaySkillXp.eligible(player) || !player.isAlive()) return 0;
        var profile = AuramAdapt.profile(player);
        if (profile == null || !AuramSkills.permits(profile, skill)) return 0;
        int learned = profile.skill(skill).adaptations().getOrDefault(id, 0);
        if (learned <= 0) return 0;
        return AdaptApi.content().adaptation(id).map(perk -> capped(learned,
                perk.getActiveInteractLevel(profile.player(), profile.player().location()))).orElse(0);
    }

    static int capped(int learned, int active) {
        return Math.max(0, Math.min(3, Math.min(learned, active)));
    }

    public static boolean mayMove(ServerPlayer player, ItemEntity drop) {
        if (!drop.isAlive() || drop.hasPickUpDelay()) return false;
        var data = new CompoundTag();
        drop.addAdditionalSaveData(data);
        return (!data.hasUUID("Owner") || player.getUUID().equals(data.getUUID("Owner")))
                && (!data.hasUUID("Thrower") || player.getUUID().equals(data.getUUID("Thrower")));
    }

    public static boolean permits(ServerPlayer player, Id id, Vec3 point) {
        var profile = AuramAdapt.profile(player);
        if (profile == null) return false;
        var ref = profile.player();
        var target = new Loc(ref.world(), point.x, point.y, point.z);
        return AdaptApi.content().adaptation(id).map(perk -> perk.getActiveInteractLevel(ref, target) > 0).orElse(false);
    }
}
