package art.arcane.auram.compat.dimensions;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;

import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.SONIC_WARD;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

public final class DimensionSonic {
    private static final Map<Entity, Impulse> SPLIT = new WeakHashMap<>();

    private DimensionSonic() {}

    record Impulse(long tick, Vec3 velocity) {
        boolean matches(long now, Vec3 applied) {
            return tick == now && velocity.distanceToSqr(applied) < 1e-12;
        }
    }

    public static boolean absorb(Entity target, double east, double up, double south) {
        if (!(target.level() instanceof ServerLevel level) || !level.getServer().isSameThread() || SPLIT.isEmpty()) return false;
        var split = SPLIT.get(target);
        return split != null && split.matches(level.getGameTime(), new Vec3(east, up, south)) && SPLIT.remove(target, split);
    }

    static boolean covers(int rank, int raised, Vec3 facing, Vec3 source, Vec3 victim, boolean self) {
        if (rank < 1 || raised < 5 || raised > 10 || source.normalize().dot(facing) < 0.5) return false;
        if (self) return true;
        double behind = -victim.dot(source.normalize());
        return rank >= 2 && behind > 0 && victim.lengthSqr() <= 25 && victim.lengthSqr() - behind * behind <= 1.0;
    }

    static void block(LivingAttackEvent event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || event.getAmount() <= 0 || !event.getSource().is(DamageTypes.SONIC_BOOM)
                || !(event.getSource().getEntity() instanceof Warden warden)) return;
        var source = warden.position().add(0, (double) 1.6F, 0);
        for (var guard : level.players()) {
            if (!guard.isBlocking() || guard.distanceToSqr(target) > 36) continue;
            int rank = benefit(guard, SONIC_WARD);
            var center = guard.getEyePosition();
            if (!covers(rank, guard.getTicksUsingItem(), guard.getLookAngle(), source.subtract(center),
                    target.getEyePosition().subtract(center), target == guard)
                    || target != guard && (!guard.hasLineOfSight(target) || !route(guard, SONIC_WARD, center, target.getEyePosition()))) continue;
            var ray = target.getEyePosition().subtract(source).normalize();
            double force = 1 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            SPLIT.put(target, new Impulse(level.getGameTime(), ray.multiply(2.5 * force, 0.5 * force, 2.5 * force)));
            event.setCanceled(true);
            var side = new Vec3(ray.z, 0, -ray.x).normalize();
            for (int offset : new int[]{-1, 1}) {
                var point = center.add(side.scale(offset));
                level.sendParticles(ParticleTypes.SONIC_BOOM, point.x, point.y, point.z, 1, 0, 0, 0, 0);
            }
            if (rank == 3) for (var mob : nearby(guard, SONIC_WARD, guard.position(), 5)) {
                double flank = side.dot(mob.position().subtract(guard.position()));
                var knockback = side.scale(Math.copySign(1.2, flank)).add(0, 0.3, 0);
                if (Math.abs(flank) >= 1 && guard.hasLineOfSight(mob) && route(guard, SONIC_WARD, mob.position(), mob.position().add(knockback))) {
                    move(mob, knockback);
                }
            }
            return;
        }
    }
}
