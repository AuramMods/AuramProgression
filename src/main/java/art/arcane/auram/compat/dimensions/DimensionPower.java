package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk;
import art.arcane.auramprogression.visibility.AdaptActions;
import art.arcane.auramprogression.visibility.VisibilityAccess;
import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;

final class DimensionPower {
    private DimensionPower() {}

    static void action(Perk perk, BiFunction<ServerPlayer, Integer, String> preview, BiConsumer<ServerPlayer, Integer> use) {
        AdaptActions.register(perk.id.toString(), player -> {
            int rank = benefit(player, perk);
            String label = rank == 0 ? null : preview.apply(player, rank);
            if (label == null) return null;
            int ticks = DimensionEffects.remaining(player, perk.id.path());
            return new AdaptActions.Offer(ticks == 0 ? label : perk.name + " · " + (ticks + 19) / 20 + "s left", ticks == 0);
        }, (player, phase) -> {
            if (phase == AdaptActions.Phase.START) {
                int rank = benefit(player, perk);
                if (rank > 0 && DimensionEffects.remaining(player, perk.id.path()) == 0) use.accept(player, rank);
            }
            return false;
        });
    }

    static boolean permits(ServerPlayer player, Perk perk, Vec3 point) {
        var level = player.serverLevel();
        var pos = BlockPos.containing(point);
        return level.isInWorldBounds(pos) && level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.mayInteract(player, pos) && VisibilityAccess.permits(player, perk.id, point)
                && (!level.dimension().location().equals(DimensionSkill.NIGHTOWL.level) || DimensionTwilight.allows(player, pos));
    }

    static boolean route(ServerPlayer player, Perk perk, Vec3 from, Vec3 to) {
        var delta = to.subtract(from);
        int steps = (int) Math.ceil(delta.length() * 2);
        if (steps > 64) return false;
        for (int step = 1; step <= steps; step++) {
            if (!permits(player, perk, from.lerp(to, (double) step / steps))) return false;
        }
        return true;
    }

    static boolean safe(ServerPlayer player, Perk perk, Entity entity, Vec3 feet) {
        var level = player.serverLevel();
        var box = entity.getBoundingBox().move(feet.subtract(entity.position()));
        if (!VisibilityFields.loaded(level, box.inflate(1)) || !level.getWorldBorder().isWithinBounds(box)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.01, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            var state = level.getBlockState(pos);
            if (!permits(player, perk, pos.getCenter()) || !state.getFluidState().isEmpty() || state.is(BlockTags.FIRE)
                    || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW)
                    || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE) || state.getBlock() instanceof CampfireBlock) return false;
        }
        var floor = BlockPos.containing(feet.add(0, -0.01, 0));
        return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) && level.noCollision(entity, box);
    }

    static boolean passage(ServerPlayer player, Perk perk, Entity entity, Vec3 to) {
        Vec3 from = entity.position();
        Vec3 delta = to.subtract(from);
        var level = player.serverLevel();
        var box = entity.getBoundingBox();
        if (!VisibilityFields.loaded(level, box.expandTowards(delta).inflate(1)) || !route(player, perk, from, to)
                || !route(player, perk, entity.getEyePosition(), entity.getEyePosition().add(delta))) return false;
        int steps = (int) Math.ceil(delta.length() * 4);
        for (int step = 1; step <= steps; step++) {
            var next = box.move(delta.scale((double) step / steps));
            if (!level.getWorldBorder().isWithinBounds(next) || !level.noCollision(entity, next)) return false;
        }
        return true;
    }

    static Vec3 beside(ServerPlayer player, Perk perk, Mob target) {
        var offset = player.position().subtract(target.position()).multiply(1, 0, 1).normalize();
        var stop = target.position().add(offset.scale(0.45 + target.getBbWidth() / 2));
        for (int height : new int[]{0, 1, -1}) {
            var landing = stop.add(0, height, 0);
            if (safe(player, perk, player, landing) && passage(player, perk, player, landing)) return landing;
        }
        return null;
    }

    static BlockPos aim(ServerPlayer player, Perk perk, double reach) {
        var start = player.getEyePosition();
        var end = start.add(player.getLookAngle().scale(reach));
        if (!VisibilityFields.loaded(player.serverLevel(), new AABB(start, end).inflate(0.01))) return null;
        var hit = player.level().clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        var pos = hit.getBlockPos();
        return hit.getType() == HitResult.Type.BLOCK && permits(player, perk, pos.getCenter()) ? pos : null;
    }

    static boolean hostile(ServerPlayer player, Perk perk, Mob mob) {
        return mob.isAlive() && enemy(player, perk, mob);
    }

    static boolean enemy(ServerPlayer player, Perk perk, Mob mob) {
        return mob.level() == player.level() && !mob.isRemoved() && VisibilityFields.ordinary(mob)
                && !player.isAlliedTo(mob) && !mob.isAlliedTo(player) && permits(player, perk, mob.position())
                && AdaptApi.content().adaptation(perk.id).map(power -> power.canDamageTarget(ModRefs.player(player), ModRefs.entity(mob))).orElse(false);
    }

    static List<Mob> nearby(ServerPlayer player, Perk perk, Vec3 center, double radius) {
        var bounds = AABB.ofSize(center, radius * 2, radius * 2, radius * 2);
        return player.level().getEntitiesOfClass(Mob.class, bounds).stream().limit(48)
                .filter(mob -> mob.distanceToSqr(center) <= radius * radius && hostile(player, perk, mob)).toList();
    }

    static Mob target(ServerPlayer player, Perk perk, double reach) {
        var eye = player.getEyePosition();
        var end = VisibilityFields.clippedEnd(player, eye, eye.add(player.getLookAngle().scale(reach)));
        if (end == null) return null;
        var hit = ProjectileUtil.getEntityHitResult(player, eye, end, new AABB(eye, end).inflate(1),
                entity -> entity instanceof Mob mob && hostile(player, perk, mob), reach * reach);
        return hit != null && hit.getEntity() instanceof Mob mob && player.hasLineOfSight(mob) ? mob : null;
    }

    static Vec3 forward(ServerPlayer player) {
        return Vec3.directionFromRotation(0, player.getYRot());
    }

    static void move(Entity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        entity.hurtMarked = true;
        entity.hasImpulse = true;
    }

    static void tell(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    static void mark(ServerPlayer player, ParticleOptions particle, Vec3 point) {
        player.serverLevel().sendParticles(player, particle, true, point.x, point.y, point.z, 1, 0, 0, 0, 0);
    }
}
