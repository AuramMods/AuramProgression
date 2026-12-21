package art.arcane.auram.compat.dimensions;

import art.arcane.auram.compat.adapt.GameplaySkillXp;
import art.arcane.auramprogression.visibility.AdaptActions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.*;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionHeavenly {
    private record Path(BlockPos last, int left, long until) {}
    private record Gust(Vec3 origin, Vec3 direction, long start, boolean turned, boolean shared) {}
    private static final Map<ServerPlayer, Path> PATHS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Gust> GUSTS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> REBOUNDS = new WeakHashMap<>();

    private DimensionHeavenly() {}

    static void install() {
        DimensionEffects.track(player -> {
            var path = PATHS.get(player);
            if (path != null) extend(player, path);
            var gust = GUSTS.get(player);
            if (gust != null) wind(player, gust);
            if (REBOUNDS.containsKey(player) && (!rebound(player) || benefit(player, SKY_VANGUARD) < 2)) REBOUNDS.remove(player);
        }, player -> {
            PATHS.remove(player);
            GUSTS.remove(player);
            REBOUNDS.remove(player);
        });
        action(CROSSWIND, (player, rank) -> equipped(player) ? "Gust right · Free · 8s" : null, (player, rank) -> {
            Vec3 side = forward(player).cross(new Vec3(0, 1, 0));
            var motion = side.scale(1.25).add(0, 0.17, 0);
            if (!equipped(player) || !passage(player, CROSSWIND, player, player.position().add(motion))
                    || !DimensionEffects.useCooldown(player, CROSSWIND.id.path(), 8)) return;
            move(player, motion);
            if (rank >= 2) GUSTS.put(player, new Gust(player.position(), side, player.level().getGameTime(), false, false));
        });
        AdaptActions.register(SKY_VANGUARD.id.toString(), player -> {
            if (!falling(player)) return null;
            int rank = benefit(player, SKY_VANGUARD);
            if (rank == 0 || target(player, SKY_VANGUARD, 12) == null) return null;
            if (rank >= 2 && rebound(player)) return new AdaptActions.Offer("Second dive · Free", true);
            int ticks = DimensionEffects.remaining(player, SKY_VANGUARD.id.path());
            return new AdaptActions.Offer(ticks == 0 ? "Valkyrie Dive · Free · 8s" : "Dive · " + (ticks + 19) / 20 + "s left", ticks == 0);
        }, (player, phase) -> {
            if (phase == AdaptActions.Phase.START && falling(player)) dive(player);
            return false;
        });
    }

    private static boolean airborne(ServerPlayer player) {
        return !player.onGround() && !player.isPassenger() && !player.isInWaterOrBubble() && !player.isInLava()
                && !player.onClimbable() && !player.getAbilities().flying;
    }

    private static boolean falling(ServerPlayer player) {
        return airborne(player) && !player.isFallFlying() && (player.fallDistance > 0 || player.getY() < player.yo);
    }

    static void jump(ServerPlayer player) {
        if (player == null || !falling(player) || DimensionEffects.remaining(player, CLOUDSTEP.id.path()) > 0) return;
        int rank = benefit(player, CLOUDSTEP);
        var floor = player.blockPosition().below();
        if (rank == 0 || !DimensionPlatforms.lay(player, floor, false, rank)) return;
        DimensionEffects.useCooldown(player, CLOUDSTEP.id.path(), 8);
        player.resetFallDistance();
        move(player, player.getDeltaMovement().multiply(1, 0, 1));
        if (rank >= 2) PATHS.put(player, new Path(floor, 8, player.level().getGameTime() + 60));
    }

    static boolean nextCloud(BlockPos last, BlockPos next) {
        return !last.equals(next) && next.getY() == last.getY() && Math.abs(next.getX() - last.getX()) <= 1
                && Math.abs(next.getZ() - last.getZ()) <= 1;
    }

    private static void extend(ServerPlayer player, Path path) {
        int rank = benefit(player, CLOUDSTEP);
        if (player.level().getGameTime() >= path.until || rank < 2 || player.isPassenger() || !path.last.closerToCenterThan(player.position(), 2)) {
            PATHS.remove(player);
            return;
        }
        if (!player.isSprinting() || Math.abs(player.getY() - path.last.getY() - 1) > 0.3) return;
        var next = BlockPos.containing(player.position().add(forward(player).scale(0.8))).atY(path.last.getY());
        if (!nextCloud(path.last, next) || !DimensionPlatforms.lay(player, next, false, rank)) return;
        if (path.left <= 1) PATHS.remove(player);
        else PATHS.put(player, new Path(next, path.left - 1, path.until));
    }

    private static boolean equipped(ServerPlayer player) {
        return airborne(player) && (player.isFallFlying() || DimensionFlightGear.cape(player));
    }

    static boolean intoWind(Vec3 facing, Vec3 gust, long age) {
        return age > 0 && age <= 30 && facing.dot(gust) < -0.65;
    }

    private static void wind(ServerPlayer player, Gust gust) {
        long age = player.level().getGameTime() - gust.start;
        int rank = benefit(player, CROSSWIND);
        if (rank < 2 || age >= 100 || !permits(player, CROSSWIND, gust.origin)) {
            GUSTS.remove(player);
            return;
        }
        boolean turned = gust.turned;
        boolean shared = gust.shared;
        if (!turned && intoWind(forward(player), gust.direction, age) && equipped(player)
                && passage(player, CROSSWIND, player, player.position().add(0, 1.2, 0))) {
            move(player, forward(player).scale(0.5).add(0, 1.2, 0));
            turned = true;
        }
        if (!shared && rank == 3) {
            var origin = gust.origin;
            if (age % 3 == 0) player.serverLevel().sendParticles(ParticleTypes.CLOUD, origin.x, origin.y, origin.z, 7, 0.5, 0.7, 0.5, 0.06);
            for (var pilot : player.serverLevel().players()) {
                if (pilot == player || pilot.distanceToSqr(origin) > 4 || !GameplaySkillXp.eligible(pilot) || !pilot.isAlive()
                        || !airborne(pilot) || !pilot.isFallFlying() && !DimensionFlightGear.jet(pilot)
                        || !player.level().mayInteract(pilot, pilot.blockPosition().above())
                        || !passage(player, CROSSWIND, pilot, pilot.position().add(0, 1.2, 0))) continue;
                move(pilot, pilot.getDeltaMovement().multiply(1, 0, 1).add(0, 1.2, 0));
                shared = true;
                break;
            }
        }
        if ((turned || age >= 30) && (rank < 3 || shared)) GUSTS.remove(player);
        else if (turned != gust.turned || shared != gust.shared) GUSTS.put(player, new Gust(gust.origin, gust.direction, gust.start, turned, shared));
    }

    private static boolean rebound(ServerPlayer player) {
        return player.level().getGameTime() < REBOUNDS.getOrDefault(player, 0L);
    }

    private static void dive(ServerPlayer player) {
        int rank = benefit(player, SKY_VANGUARD);
        if (rank == 0) return;
        var monster = target(player, SKY_VANGUARD, 12);
        if (monster == null || monster.getY() >= player.getY()) return;
        var landing = beside(player, SKY_VANGUARD, monster);
        boolean second = rank >= 2 && rebound(player);
        if (landing == null || !second && !DimensionEffects.useCooldown(player, SKY_VANGUARD.id.path(), 8)) return;
        REBOUNDS.remove(player);
        player.teleportTo(landing.x, landing.y, landing.z);
        player.resetFallDistance();
        DimensionHellscape.stun(monster, 40);
        if (rank == 3 && player.isBlocking()) {
            for (var mob : nearby(player, SKY_VANGUARD, landing, 4)) {
                if (player.hasLineOfSight(mob) && passage(player, SKY_VANGUARD, mob, mob.position().add(0, 1, 0))) move(mob, new Vec3(0, 1, 0));
            }
        }
        if (rank >= 2 && !second && passage(player, SKY_VANGUARD, player, landing.add(0, 1, 0))) {
            REBOUNDS.put(player, player.level().getGameTime() + 60);
            move(player, new Vec3(0, 0.95, 0));
        } else move(player, Vec3.ZERO);
    }
}
