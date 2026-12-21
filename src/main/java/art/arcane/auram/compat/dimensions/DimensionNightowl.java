package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.DUSK_HUNTER;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.WINTER_HIDE;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionNightowl {
    private static final Map<ServerPlayer, Wake> WAKES = new WeakHashMap<>();
    private static final Map<ServerPlayer, Mantle> MANTLES = new WeakHashMap<>();
    private static final ResourceLocation FROSTED = ResourceLocation.parse("twilightforest:frosted");

    private static final class Wake {
        final int rank;
        final boolean scales;
        final long expires;
        final List<Vec3> path = new ArrayList<>();
        float yaw;
        boolean stopped;

        Wake(ServerPlayer player, int rank) {
            this.rank = rank;
            scales = rank == 3 && player.isShiftKeyDown();
            expires = player.level().getGameTime() + 68;
            path.add(player.position());
            yaw = player.getYRot();
        }
    }

    private static final class Mantle {
        boolean charged;
        final List<Vec3> ridge = new ArrayList<>();
        long slammed;
        Mob thrown;
        Vec3 landing;
    }

    private DimensionNightowl() {}

    static void install() {
        DimensionEffects.track(DimensionNightowl::tick, player -> {
            stop(player);
            MANTLES.remove(player);
        });
        action(DUSK_HUNTER, (player, rank) -> !onFoot(player) ? null : rank == 3 && player.isShiftKeyDown()
                ? "Dash and raise scales · 8s" : "Dash through smoke · 8s", (player, rank) -> {
            if (!onFoot(player)) return;
            var wake = new Wake(player, rank);
            if (!advance(player, wake)) return;
            DimensionEffects.useCooldown(player, DUSK_HUNTER.id.path(), 8);
            WAKES.put(player, wake);
        });
        action(WINTER_HIDE, (player, rank) -> {
            var mantle = MANTLES.get(player);
            if (rank < 2 || mantle == null || !onFoot(player) || mantle.thrown != null) return null;
            if (rank == 3 && !mantle.ridge.isEmpty() && chilled(player) != null) return "Throw into the ridge · Shatter ice";
            return mantle.charged ? "Slam ice ridge · 1 cold charge" : null;
        }, DimensionNightowl::slam);
    }

    private static boolean onFoot(ServerPlayer player) {
        return player.onGround() && !player.isPassenger() && !player.isSleeping() && !player.isFallFlying();
    }

    static float turn(float yaw, float look, int rank, int step) {
        return yaw + (rank == 1 ? step < 4 ? 8 : -8 : Mth.clamp(Mth.wrapDegrees(look - yaw), -35, 35));
    }

    private static boolean advance(ServerPlayer player, Wake wake) {
        int step = wake.path.size() - 1;
        if (step >= 8 || player.isPassenger() || player.isSleeping() || player.distanceToSqr(wake.path.get(step)) > 0.25) return false;
        wake.yaw = turn(wake.yaw, player.getYRot(), wake.rank, step);
        var dest = player.position().add(Vec3.directionFromRotation(0, wake.yaw));
        if (!safe(player, DUSK_HUNTER, player, dest) || !passage(player, DUSK_HUNTER, player, dest)
                || !safe(player, DUSK_HUNTER, player, player.position().lerp(dest, 0.5))) return false;
        if (!VisibilityFields.clear(player, DUSK_HUNTER.id.toString(), wake.rank, player.getEyePosition(),
                dest.add(0, player.getEyeHeight(), 0), 1.5F, wake.rank == 1 ? 10 : 60, wake.rank >= 2)) return false;
        player.teleportTo(dest.x, dest.y, dest.z);
        player.setOnGround(true);
        move(player, Vec3.ZERO);
        wake.path.add(dest);
        return true;
    }

    static AABB wall(Vec3 point) {
        return new AABB(point.x - 0.55, point.y, point.z - 0.55, point.x + 0.55, point.y + 2.5, point.z + 0.55);
    }

    static List<VoxelShape> scales(Mob mob, AABB sweep, List<VoxelShape> original) {
        if (WAKES.isEmpty() || !VisibilityFields.ordinary(mob)) return original;
        var result = original;
        for (var entry : WAKES.entrySet()) {
            var wake = entry.getValue();
            var owner = entry.getKey();
            if (!wake.scales || owner.level() != mob.level() || wake.expires <= mob.level().getGameTime()) continue;
            for (var point : wake.path) {
                var box = wall(point);
                if (!box.intersects(sweep) || benefit(owner, DUSK_HUNTER) < 3 || !permits(owner, DUSK_HUNTER, point)
                        || !hostile(owner, DUSK_HUNTER, mob)) continue;
                if (result == original) result = new ArrayList<>(original);
                result.add(Shapes.create(box));
            }
        }
        return result;
    }

    private static void stop(ServerPlayer player) {
        if (WAKES.remove(player) != null) VisibilityFields.stop(player, DUSK_HUNTER.id.toString());
    }

    private static Mob chilled(ServerPlayer player) {
        var mob = target(player, WINTER_HIDE, 5);
        var frost = ForgeRegistries.MOB_EFFECTS.getValue(FROSTED);
        return mob != null && !mob.isPassenger() && !mob.isVehicle() && (mob.getTicksFrozen() > 0 || frost != null && mob.hasEffect(frost)) ? mob : null;
    }

    private static void slam(ServerPlayer player, int rank) {
        var mantle = MANTLES.get(player);
        if (rank < 2 || !onFoot(player) || mantle == null || mantle.thrown != null) return;
        long now = player.level().getGameTime();
        if (rank == 3 && !mantle.ridge.isEmpty() && now - mantle.slammed < 100) {
            var mob = chilled(player);
            if (mob != null) {
                for (int index = Math.min(mantle.ridge.size() - 1, (int) (now - mantle.slammed)); index >= 0; index--) {
                    var point = mantle.ridge.get(index);
                    if (mob.distanceToSqr(point) < 1 || mob.distanceToSqr(point) > 64 || !safe(player, WINTER_HIDE, mob, point)
                            || !passage(player, WINTER_HIDE, mob, point)) continue;
                    mantle.thrown = mob;
                    mantle.landing = point;
                    return;
                }
                return;
            }
        }
        if (!mantle.charged) return;
        var direction = forward(player);
        var path = new ArrayList<Vec3>();
        for (int step = 1; step <= 8; step++) {
            var point = player.position().add(direction.scale(step));
            if (!safe(player, WINTER_HIDE, player, point) || !passage(player, WINTER_HIDE, player, point)) break;
            path.add(point);
        }
        if (path.isEmpty()) return;
        mantle.charged = false;
        mantle.ridge.clear();
        mantle.ridge.addAll(path);
        mantle.slammed = now;
        player.level().playSound(null, player.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1, 0.5F);
    }

    static boolean captures(int frozen, int required, boolean frosted) {
        return frosted || frozen * 2 >= required;
    }

    private static void tick(ServerPlayer player) {
        long now = player.level().getGameTime();
        var wake = WAKES.get(player);
        if (wake != null) {
            if (now >= wake.expires || benefit(player, DUSK_HUNTER) < wake.rank) stop(player);
            else {
                if (!wake.stopped) wake.stopped = !advance(player, wake);
                if (wake.scales && now % 4 == 0) for (var point : wake.path) {
                    player.serverLevel().sendParticles(ParticleTypes.WAX_OFF, point.x, point.y + 1.2, point.z, 6, 0.2, 0.7, 0.2, 0);
                }
            }
        }
        var frost = ForgeRegistries.MOB_EFFECTS.getValue(FROSTED);
        boolean frosted = frost != null && player.hasEffect(frost);
        boolean capture = captures(player.getTicksFrozen(), player.getTicksRequiredToFreeze(), frosted);
        if (!capture && !MANTLES.containsKey(player)) return;
        int rank = benefit(player, WINTER_HIDE);
        if (rank == 0) {
            MANTLES.remove(player);
            return;
        }
        var mantle = MANTLES.computeIfAbsent(player, ignored -> new Mantle());
        if (capture && permits(player, WINTER_HIDE, player.position())) {
            if (frosted) player.removeEffect(frost);
            player.setTicksFrozen(0);
            if (!mantle.charged) tell(player, "Yeti Mantle · Cold caught");
            mantle.charged = true;
        }
        long age = now - mantle.slammed;
        if (rank < 2 || age >= 100 || mantle.ridge.stream().anyMatch(point -> !permits(player, WINTER_HIDE, point))) {
            mantle.ridge.clear();
            mantle.thrown = null;
        }
        if (mantle.ridge.isEmpty()) return;
        for (int index = 0; index < mantle.ridge.size() && index <= age; index++) {
            var point = mantle.ridge.get(index);
            if (age % 6 == 0 || age == index) ice(player, point, 8);
            if (age == index || age % 10 == 0) for (var mob : nearby(player, WINTER_HIDE, point, 1.35)) {
                var end = VisibilityFields.clippedEnd(player, point.add(0, 0.8, 0), mob.getEyePosition());
                if (end == null || end.distanceToSqr(mob.getEyePosition()) > 0.01 || !mob.canFreeze()) continue;
                mob.setTicksFrozen(mob.getTicksRequiredToFreeze());
                if (frost != null) mob.addEffect(new MobEffectInstance(frost, 40, 1), player);
                mob.getNavigation().stop();
                move(mob, Vec3.ZERO);
            }
        }
        var mob = mantle.thrown;
        if (mob == null) return;
        if (rank < 3 || !hostile(player, WINTER_HIDE, mob) || mob.isPassenger() || mob.isVehicle()
                || !passage(player, WINTER_HIDE, mob, mantle.landing) || !safe(player, WINTER_HIDE, mob, mantle.landing)) {
            mantle.thrown = null;
            return;
        }
        var delta = mantle.landing.subtract(mob.position());
        if (delta.lengthSqr() > 2.25) {
            move(mob, delta.normalize().scale(1.5));
            return;
        }
        mob.teleportTo(mantle.landing.x, mantle.landing.y, mantle.landing.z);
        move(mob, Vec3.ZERO);
        mantle.thrown = null;
        mantle.ridge.clear();
        ice(player, mantle.landing, 48);
        mob.hurt(player.damageSources().playerAttack(player), 12);
    }

    private static void ice(ServerPlayer player, Vec3 point, int count) {
        player.serverLevel().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()),
                point.x, point.y + 0.45, point.z, count, 0.35, 0.4, 0.35, 0.03);
    }
}
