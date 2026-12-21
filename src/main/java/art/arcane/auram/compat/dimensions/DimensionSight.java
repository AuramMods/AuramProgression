package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;

public final class DimensionSight {
    static final int DUST_TICKS = 20;
    static final int BLIND_TICKS = 40;
    private static final double RADIUS = 1.5;
    private static final Map<ServerPlayer, DimensionSight> ACTIVE = new WeakHashMap<>();
    private final ArrayDeque<Puff> trail = new ArrayDeque<>();
    private UUID blinded;
    private long blindUntil;

    private record Puff(Vec3 center, long expires) {}

    static DimensionSight of(ServerPlayer player) {
        return ACTIVE.computeIfAbsent(player, ignored -> new DimensionSight());
    }

    static void forget(ServerPlayer player) {
        ACTIVE.remove(player);
    }

    static void tick(ServerPlayer player) {
        var sight = ACTIVE.get(player);
        if (sight == null) return;
        sight.expire(player.level().getGameTime(),
                !sight.trail.isEmpty() && DimensionAdaptations.benefit(player, DimensionAdaptations.Perk.DUNE_SURF) == 3,
                sight.blinded != null && DimensionAdaptations.benefit(player, DimensionAdaptations.Perk.SCARAB_GUARD) > 0
                        && player.serverLevel().getEntity(sight.blinded) instanceof Mob attacker
                        && DimensionScarabGuard.valid(player, attacker));
        if (sight.trail.isEmpty() && sight.blinded == null) forget(player);
    }

    void expire(long now, boolean surf, boolean guard) {
        while (!trail.isEmpty() && (!surf || now >= trail.getFirst().expires)) trail.removeFirst();
        if (!guard || now >= blindUntil) blinded = null;
    }

    void dust(Vec3 center, long now) {
        trail.addLast(new Puff(center, now + DUST_TICKS));
    }

    void blind(UUID attacker, long now) {
        blinded = attacker;
        blindUntil = now + BLIND_TICKS;
    }

    public static boolean blocked(LivingEntity observer, ServerPlayer player) {
        if (observer.level() != player.level() || !player.server.isSameThread()) return false;
        var sight = ACTIVE.get(player);
        if (sight == null && !DimensionVeil.active() || !VisibilityFields.ordinary(observer) || observer.isAlliedTo(player)) return false;
        return DimensionVeil.hides(observer, player) || sight != null && sight.obscures(observer.getUUID(), observer.getEyePosition(), player.getEyePosition(),
                player.level().getGameTime(), point -> VisibilityFields.inVent(player.serverLevel(), point));
    }

    boolean obscures(UUID observer, Vec3 from, Vec3 to, long now, Predicate<Vec3> cleared) {
        if (observer.equals(blinded) && now < blindUntil) return true;
        Vec3 ray = to.subtract(from);
        double length = ray.lengthSqr();
        if (length < 1.0E-6) return false;
        for (Puff puff : trail) {
            if (now >= puff.expires) continue;
            double along = puff.center.subtract(from).dot(ray) / length;
            if (along < 0 || along > 1) continue;
            Vec3 point = from.add(ray.scale(along));
            if (point.distanceToSqr(puff.center) < RADIUS * RADIUS && !cleared.test(point)) return true;
        }
        return false;
    }

    static void pursuit(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide || ACTIVE.isEmpty() && !DimensionVeil.active()) return;
        if (mob.getTarget() instanceof ServerPlayer player && blocked(mob, player)) {
            mob.setTarget(null);
            mob.getNavigation().stop();
        }
        var brain = mob.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) instanceof ServerPlayer player
                && blocked(mob, player)) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            mob.getNavigation().stop();
        }
    }
}
