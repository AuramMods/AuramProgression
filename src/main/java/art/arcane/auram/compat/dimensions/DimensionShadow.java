package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.SHADOW_FEED;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionShadow {
    private record Hunt(long expires, Vec3 point, Vec3 direction, UUID quarry, boolean lunged, int steps) {}
    private static final Map<ServerPlayer, Hunt> HUNTS = new WeakHashMap<>();

    private DimensionShadow() {}

    static void install() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, DimensionShadow::kill);
        DimensionEffects.track(DimensionShadow::tick, HUNTS::remove);
        action(SHADOW_FEED, (player, rank) -> {
            var hunt = HUNTS.get(player);
            if (hunt == null || hunt.lunged || hunt.expires <= player.level().getGameTime()) return null;
            if (hunt.point == null) return "Scout the dark · 1 shadow";
            return rank >= 2 && hunt.quarry != null && !player.isPassenger() ? "Lunge to quarry · Free" : null;
        }, DimensionShadow::cast);
    }

    private static void kill(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || !(event.getEntity() instanceof Mob mob)
                || event.getSource().getDirectEntity() != player && !(event.getSource().getDirectEntity() instanceof Projectile)) return;
        int rank = benefit(player, SHADOW_FEED);
        if (rank == 0 || !enemy(player, SHADOW_FEED, mob)) return;
        long now = player.level().getGameTime();
        var previous = HUNTS.get(player);
        if (rank == 3 && previous != null && previous.expires > now && mob.getUUID().equals(previous.quarry)) {
            var origin = player.getEyePosition();
            var next = nearby(player, SHADOW_FEED, origin, 12).stream().filter(other -> other != mob && player.hasLineOfSight(other)
                    && dark(player, other.getEyePosition())).min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
            if (next != null) {
                HUNTS.put(player, new Hunt(now + 200, origin, next.getEyePosition().subtract(origin).normalize(), null, false, 0));
                tell(player, "Shadow hunting " + next.getName().getString());
                return;
            }
        }
        HUNTS.put(player, new Hunt(now + 200, null, null, null, false, 0));
    }

    private static boolean dark(ServerPlayer player, Vec3 point) {
        return permits(player, SHADOW_FEED, point) && player.level().getMaxLocalRawBrightness(BlockPos.containing(point)) <= 7;
    }

    private static void cast(ServerPlayer player, int rank) {
        var hunt = HUNTS.get(player);
        long now = player.level().getGameTime();
        if (hunt == null || hunt.expires <= now || hunt.lunged) return;
        if (hunt.point == null) {
            var start = player.getEyePosition();
            if (!dark(player, start.add(player.getLookAngle()))) {
                tell(player, "Aim into darkness.");
                return;
            }
            HUNTS.put(player, new Hunt(now + 200, start, player.getLookAngle(), null, false, 0));
        } else if (rank >= 2 && !player.isPassenger() && hunt.quarry != null && player.serverLevel().getEntity(hunt.quarry) instanceof Mob target
                && target.distanceToSqr(player) <= 144 && hostile(player, SHADOW_FEED, target) && player.hasLineOfSight(target)) {
            var landing = beside(player, SHADOW_FEED, target);
            if (landing == null) return;
            player.teleportTo(landing.x, landing.y, landing.z);
            move(player, Vec3.ZERO);
            HUNTS.put(player, new Hunt(hunt.expires, hunt.point, hunt.direction, hunt.quarry, true, hunt.steps));
        }
    }

    private static void tick(ServerPlayer player) {
        var hunt = HUNTS.get(player);
        if (hunt == null) return;
        if (hunt.expires <= player.level().getGameTime() || benefit(player, SHADOW_FEED) == 0) {
            HUNTS.remove(player);
            return;
        }
        if (hunt.point == null || hunt.lunged) return;
        var point = hunt.point;
        if (hunt.quarry != null) {
            if (!(player.serverLevel().getEntity(hunt.quarry) instanceof Mob mob) || !hostile(player, SHADOW_FEED, mob)
                    || mob.distanceToSqr(player) > 144 || !player.hasLineOfSight(mob)) {
                HUNTS.remove(player);
                return;
            }
            point = mob.getEyePosition();
        } else {
            var next = point.add(hunt.direction.scale(0.5));
            var end = VisibilityFields.clippedEnd(player, point, next);
            if (hunt.steps >= 24 || next.distanceToSqr(player.getEyePosition()) > 144 || end == null || end.distanceToSqr(next) > 0.001 || !dark(player, next)) {
                tell(player, "Shadow stopped at " + BlockPos.containing(point).toShortString());
                HUNTS.remove(player);
                return;
            }
            point = next;
            var target = nearby(player, SHADOW_FEED, point, 2.5).stream().filter(player::hasLineOfSight).findFirst().orElse(null);
            if (target != null) tell(player, target.getName().getString() + " at " + target.blockPosition().toShortString());
            HUNTS.put(player, new Hunt(hunt.expires, point, hunt.direction, target == null ? null : target.getUUID(), false, hunt.steps + 1));
        }
        if (SHADOW_FEED.markers(player)) mark(player, ParticleTypes.SOUL_FIRE_FLAME, point);
    }
}
