package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.visibility.AdaptActions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingFallEvent;

import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.STILL_AIR;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionLevitation {
    private static final String LIFT = "auram:stored_lift";
    private static final Map<ServerPlayer, Long> DIVING = new WeakHashMap<>();

    private DimensionLevitation() {}

    static void install() {
        MinecraftForge.EVENT_BUS.addListener(DimensionLevitation::land);
        DimensionEffects.track(DimensionLevitation::tick, DIVING::remove);
        AdaptActions.register(STILL_AIR.id.toString(), DimensionLevitation::preview, DimensionLevitation::pilot);
    }

    private static AdaptActions.Offer preview(ServerPlayer player) {
        boolean lifted = player.hasEffect(MobEffects.LEVITATION);
        boolean shell = player.getMainHandItem().is(Items.SHULKER_SHELL);
        if (player.isPassenger() || !lifted && !shell) return null;
        int rank = benefit(player, STILL_AIR);
        if (rank == 0) return null;
        if (rank == 3 && shell) {
            boolean full = player.getMainHandItem().getTagElement(LIFT) != null;
            if (lifted && !full) return new AdaptActions.Offer("Store lift in one shell", player.getMainHandItem().getCount() == 1);
            if (full && !lifted) return new AdaptActions.Offer("Release stored lift", true);
        }
        if (!lifted) return null;
        return new AdaptActions.Offer(rank >= 2 && player.getXRot() > 55 ? "Dive · Spend lift" : "Hold to steer · Crouch to level out · Free", true);
    }

    static Vec3 velocity(Vec3 forward, boolean level, boolean dive, int amplifier) {
        return forward.scale(dive ? 0.3 : 0.55).add(0, dive ? -0.95 : level ? -0.0125 * (amplifier + 1) : 0.05 * (amplifier + 1), 0);
    }

    private static boolean pilot(ServerPlayer player, AdaptActions.Phase phase) {
        if (phase == AdaptActions.Phase.STOP || player.isPassenger()) return false;
        int rank = benefit(player, STILL_AIR);
        if (rank == 0) return false;
        var effect = player.getEffect(MobEffects.LEVITATION);
        var shell = player.getMainHandItem();
        if (phase == AdaptActions.Phase.START && rank == 3 && shell.is(Items.SHULKER_SHELL) && shell.getCount() == 1) {
            CompoundTag stored = shell.getTagElement(LIFT);
            if (stored == null && effect != null && !effect.isInfiniteDuration() && player.removeEffect(MobEffects.LEVITATION)) {
                shell.addTagElement(LIFT, effect.save(new CompoundTag()));
                tell(player, "Stored " + effect.getDuration() + " ticks of lift.");
                return false;
            }
            if (effect == null && stored != null) {
                var restored = MobEffectInstance.load(stored);
                if (restored != null && restored.getEffect() == MobEffects.LEVITATION && restored.getDuration() > 0
                        && player.addEffect(restored)) shell.removeTagKey(LIFT);
                return false;
            }
        }
        if (effect == null) return false;
        boolean dive = rank >= 2 && player.getXRot() > 55;
        var motion = velocity(forward(player), player.isShiftKeyDown(), dive, effect.getAmplifier());
        if (!route(player, STILL_AIR, player.position(), player.position().add(motion))) return false;
        if (dive) {
            if (!player.removeEffect(MobEffects.LEVITATION)) return false;
            DIVING.put(player, player.level().getGameTime() + 160);
        }
        move(player, motion);
        return !dive;
    }

    private static void tick(ServerPlayer player) {
        var expiry = DIVING.get(player);
        if (expiry == null) return;
        if (player.onGround() || player.isPassenger() || player.isInWater() || player.isFallFlying()
                || player.level().getGameTime() >= expiry || benefit(player, STILL_AIR) < 2) DIVING.remove(player);
    }

    private static void land(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && DIVING.remove(player) != null && benefit(player, STILL_AIR) >= 2) {
            event.setCanceled(true);
        }
    }
}
