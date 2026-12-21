package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.NIGHT_SKIN;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionVeil {
    private static final ResourceLocation ROCKSHROOM = ResourceLocation.fromNamespaceAndPath("midnight", "rockshroom");
    private static final Map<ServerPlayer, Patch> PATCHES = new WeakHashMap<>();
    private static final Map<ServerPlayer, Anchor> FIRST = new WeakHashMap<>();
    private record Anchor(BlockPos pos, long until) {}

    record Patch(Vec3 from, Vec3 to, boolean shared, long until) {
        boolean hides(Vec3 feet, boolean owner, double distanceSquared, long now) {
            if (now >= until || !owner && !shared || distanceSquared <= 36) return false;
            Vec3 axis = to.subtract(from);
            double fraction = axis.lengthSqr() == 0 ? 0 : Math.min(1, Math.max(0, feet.subtract(from).dot(axis) / axis.lengthSqr()));
            return feet.distanceToSqr(from.lerp(to, fraction)) <= 6.25;
        }
    }

    private DimensionVeil() {}

    static void install() {
        DimensionEffects.track(DimensionVeil::tick, player -> {
            PATCHES.remove(player);
            FIRST.remove(player);
        });
        action(NIGHT_SKIN, (player, rank) -> {
            if (rank == 3 && mushroom(player) != null) return FIRST.containsKey(player) ? "Join Rockshrooms · 30s" : "Mark first Rockshroom";
            return holding(player) ? "Grow shade · 1 Rockshroom · 30s" : null;
        }, DimensionVeil::grow);
    }

    static boolean active() {
        return !PATCHES.isEmpty();
    }

    static boolean hides(LivingEntity observer, ServerPlayer target) {
        if (!(observer instanceof Mob mob) || PATCHES.isEmpty()) return false;
        for (var entry : PATCHES.entrySet()) {
            var owner = entry.getKey();
            var patch = entry.getValue();
            if (owner.level() == target.level() && patch.hides(target.position(), owner == target, target.distanceToSqr(mob), target.level().getGameTime())
                    && permits(owner, NIGHT_SKIN, target.position()) && hostile(owner, NIGHT_SKIN, mob)) return true;
        }
        return false;
    }

    private static boolean holding(ServerPlayer player) {
        return ROCKSHROOM.equals(ForgeRegistries.ITEMS.getKey(player.getMainHandItem().getItem()));
    }

    private static boolean growing(ServerPlayer player, BlockPos pos) {
        return permits(player, NIGHT_SKIN, pos.getCenter()) && ROCKSHROOM.equals(ForgeRegistries.BLOCKS.getKey(player.level().getBlockState(pos).getBlock()));
    }

    private static BlockPos mushroom(ServerPlayer player) {
        var pos = aim(player, NIGHT_SKIN, 12);
        return pos != null && growing(player, pos) ? pos : null;
    }

    private static void grow(ServerPlayer player, int rank) {
        var next = rank == 3 ? mushroom(player) : null;
        long now = player.level().getGameTime();
        if (next != null) {
            var first = FIRST.get(player);
            if (first == null || first.until <= now || !growing(player, first.pos) || next.equals(first.pos)) {
                FIRST.put(player, new Anchor(next, now + 600));
                tell(player, "Mark a second Rockshroom within 12 blocks.");
                return;
            }
            var patch = new Patch(first.pos.getCenter(), next.getCenter(), true, now + 600);
            if (!crossing(player, patch)) {
                tell(player, "Choose a clear crossing up to 12 blocks long.");
                return;
            }
            PATCHES.put(player, patch);
        } else {
            if (!holding(player) || !player.onGround() || !permits(player, NIGHT_SKIN, player.position())) return;
            player.getMainHandItem().shrink(1);
            PATCHES.put(player, new Patch(player.position(), player.position(), false, now + 600));
        }
        FIRST.remove(player);
        tell(player, "Rockshroom shade · 30 seconds");
    }

    private static boolean crossing(ServerPlayer player, Patch patch) {
        if (patch.from.distanceToSqr(patch.to) > 144 || !growing(player, BlockPos.containing(patch.from))
                || !growing(player, BlockPos.containing(patch.to))) return false;
        var start = patch.from.add(0, 1, 0);
        var end = patch.to.add(0, 1, 0);
        var stop = VisibilityFields.clippedEnd(player, start, end);
        return stop != null && stop.distanceToSqr(end) < 0.01 && route(player, NIGHT_SKIN, start, end);
    }

    private static void tick(ServerPlayer player) {
        var first = FIRST.get(player);
        var patch = PATCHES.get(player);
        if (first == null && patch == null) return;
        long now = player.level().getGameTime();
        int rank = benefit(player, NIGHT_SKIN);
        if (first != null && (rank < 3 || first.until <= now || !growing(player, first.pos))) FIRST.remove(player);
        if (patch == null) return;
        if (rank == 0 || now >= patch.until || !permits(player, NIGHT_SKIN, patch.from)
                || patch.shared && (rank < 3 || !crossing(player, patch))) {
            PATCHES.remove(player);
            return;
        }
        if (!patch.shared && rank >= 2 && player.isShiftKeyDown() && player.distanceToSqr(patch.from) <= 6.25
                && permits(player, NIGHT_SKIN, player.position())) {
            patch = new Patch(player.position(), player.position(), false, patch.until);
            PATCHES.put(player, patch);
        }
        if (now % 8 == 0) {
            int steps = 1 + (int) patch.from.distanceTo(patch.to);
            for (int step = 0; step <= steps; step++) {
                var point = patch.from.lerp(patch.to, (double) step / steps);
                player.serverLevel().sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, point.x, point.y + 1, point.z, 3, 0.75, 0.3, 0.75, 0);
            }
        }
    }
}
