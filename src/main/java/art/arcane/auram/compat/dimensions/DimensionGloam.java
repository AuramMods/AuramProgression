package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.GLOAM_SIGHT;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionGloam {
    private record Light(BlockPos camp, Vec3 facing, long until) {}
    private static final Map<ServerPlayer, Light> LIGHTS = new WeakHashMap<>();

    private DimensionGloam() {}

    static void install() {
        DimensionEffects.track(DimensionGloam::tick, DimensionGloam::stop);
        action(GLOAM_SIGHT, (player, rank) -> {
            if (LIGHTS.containsKey(player)) return "Lower lantern";
            if (rank == 3 && camp(player) != null) return "Light camp · Free · 30s";
            return rank >= 2 && holding(player) ? "Raise lantern · Free" : null;
        }, (player, rank) -> {
            if (LIGHTS.containsKey(player)) {
                stop(player);
                return;
            }
            var camp = rank == 3 ? camp(player) : null;
            if (rank < 2 || camp == null && !holding(player)) return;
            var light = new Light(camp, forward(player), player.level().getGameTime() + 600);
            if (clear(player, light)) LIGHTS.put(player, light);
        });
    }

    private static boolean holding(ServerPlayer player) {
        return player.isHolding(stack -> stack.getItem() instanceof BlockItem item && item.getBlock() instanceof LanternBlock);
    }

    private static boolean hanging(ServerPlayer player, BlockPos pos) {
        if (!permits(player, GLOAM_SIGHT, pos.getCenter())) return false;
        var state = player.level().getBlockState(pos);
        return state.getBlock() instanceof LanternBlock && state.getValue(LanternBlock.HANGING);
    }

    private static BlockPos camp(ServerPlayer player) {
        var pos = aim(player, GLOAM_SIGHT, 6);
        return pos != null && hanging(player, pos) ? pos : null;
    }

    private static boolean clear(ServerPlayer player, Light light) {
        boolean camp = light.camp != null;
        var start = camp ? light.camp.getCenter().add(0, -0.6, 0) : player.getEyePosition();
        var end = start.add((camp ? light.facing : player.getLookAngle()).scale(12));
        if (!permits(player, GLOAM_SIGHT, start) || !player.level().isEmptyBlock(BlockPos.containing(start))) return false;
        return VisibilityFields.clear(player, GLOAM_SIGHT.id.toString(), camp ? 3 : 2, start, end, 1.2f,
                camp ? 600 : 6, camp);
    }

    private static void stop(ServerPlayer player) {
        if (LIGHTS.remove(player) != null) VisibilityFields.stop(player, GLOAM_SIGHT.id.toString());
    }

    private static void tick(ServerPlayer player) {
        var light = LIGHTS.get(player);
        if (light == null && player.tickCount % 5 != 0) return;
        int rank = benefit(player, GLOAM_SIGHT);
        if (light != null) {
            if (light.camp != null) {
                if (rank < 3 || player.level().getGameTime() >= light.until || !hanging(player, light.camp)) stop(player);
            } else if (rank < 2 || !holding(player) || player.tickCount % 4 == 0 && !clear(player, light)) stop(player);
        }
        if (rank == 0 || player.tickCount % 5 != 0 || !GLOAM_SIGHT.markers(player)) return;
        int[] targets = nearby(player, GLOAM_SIGHT, player.position(), 12).stream()
                .filter(mob -> !mob.isInvisibleTo(player) && player.hasLineOfSight(mob)).limit(12).mapToInt(Entity::getId).toArray();
        if (targets.length > 0) DimensionPlatforms.outlines(player, targets);
    }
}
