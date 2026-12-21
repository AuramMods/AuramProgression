package art.arcane.auram.compat.dimensions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Predicate;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.SCARAB_GUARD;

final class DimensionScarabSwarm {
    private static final ResourceLocation SCARAB = ResourceLocation.fromNamespaceAndPath("atum", "scarab");
    private static final int SEARCH_LIMIT = 128;
    private final List<Scarab> beetles = new ArrayList<>(3);
    private final long expires;
    private BlockPos cell;
    private BlockPos goal;
    private ArrayDeque<BlockPos> route;
    private boolean halfway;

    private DimensionScarabSwarm(BlockPos cell, long now) {
        this.cell = cell;
        this.expires = now + 80;
    }

    static DimensionScarabSwarm release(ServerPlayer player, Vec3 start) {
        var level = player.serverLevel();
        var item = ForgeRegistries.ITEMS.getValue(SCARAB);
        var swarm = new DimensionScarabSwarm(BlockPos.containing(start), level.getGameTime());
        if (item == null || !swarm.open(player, swarm.cell)) return null;
        for (int index = 0; index < 3; index++) {
            var beetle = new Scarab(level, new ItemStack(item));
            beetle.moveTo(Vec3.atCenterOf(swarm.cell));
            if (!level.addFreshEntity(beetle)) {
                swarm.discard();
                return null;
            }
            swarm.beetles.add(beetle);
        }
        level.playSound(null, swarm.cell, SoundEvents.BEE_LOOP_AGGRESSIVE, SoundSource.PLAYERS, 0.6F, 1.5F);
        return swarm;
    }

    boolean chase(ServerPlayer player, Mob attacker) {
        var level = player.serverLevel();
        long now = level.getGameTime();
        if (now >= expires || beetles.stream().anyMatch(Scarab::isRemoved) || !open(player, cell)) return false;
        BlockPos target = BlockPos.containing(attacker.getEyePosition());
        if (!halfway && cell.equals(target)) {
            attacker.hurt(level.damageSources().indirectMagic(beetles.get(0), player), 6F);
            return false;
        }
        if (!halfway && (!target.equals(goal) || route.isEmpty() || !open(player, route.getFirst()))) {
            goal = target;
            route = route(cell, goal, pos -> open(player, pos));
        }
        if (route.isEmpty()) return false;
        BlockPos next = route.getFirst();
        if (!open(player, next)) return false;
        halfway = !halfway;
        Vec3 center = Vec3.atCenterOf(next);
        if (halfway) center = center.lerp(Vec3.atCenterOf(cell), 0.5);
        else cell = route.removeFirst();
        for (int index = 0; index < beetles.size(); index++) {
            double angle = now * 0.45 + index * Math.PI * 2 / 3;
            beetles.get(index).setPos(center.add(0.27 * Math.cos(angle), 0.22 * Math.sin(angle), 0.27 * Math.sin(angle)));
        }
        return true;
    }

    void discard() {
        beetles.forEach(Scarab::discard);
    }

    private boolean open(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        if (pos.distToCenterSqr(player.position()) > DimensionScarabGuard.RANGE * DimensionScarabGuard.RANGE
                || !DimensionPower.permits(player, SCARAB_GUARD, pos.getCenter())) return false;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        var state = chunk.getBlockState(pos);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty();
    }

    private record Step(BlockPos pos, Step parent, int cost, int estimate) {}

    static ArrayDeque<BlockPos> route(BlockPos start, BlockPos target, Predicate<BlockPos> open) {
        var path = new ArrayDeque<BlockPos>();
        var queue = new PriorityQueue<>(Comparator.comparingInt(Step::estimate).thenComparingInt(step -> -step.cost));
        var seen = new HashSet<BlockPos>();
        queue.add(new Step(start, null, 0, start.distManhattan(target)));
        seen.add(start);
        for (int count = 0; count < SEARCH_LIMIT && !queue.isEmpty(); count++) {
            Step current = queue.remove();
            if (current.pos.equals(target)) {
                for (Step step = current; step.parent != null; step = step.parent) path.addFirst(step.pos);
                break;
            }
            for (var side : Direction.values()) {
                BlockPos next = current.pos.relative(side);
                if (!seen.add(next) || !open.test(next)) continue;
                int cost = current.cost + 1;
                queue.add(new Step(next, current, cost, cost + next.distManhattan(target)));
            }
        }
        return path;
    }

    private static final class Scarab extends Display.ItemDisplay {
        Scarab(ServerLevel level, ItemStack scarab) {
            super(EntityType.ITEM_DISPLAY, level);
            var data = new CompoundTag();
            data.put("item", scarab.save(new CompoundTag()));
            data.putString("billboard", "center");
            data.putString("item_display", "ground");
            readAdditionalSaveData(data);
        }

        @Override public boolean shouldBeSaved() { return false; }
        @Override public boolean isIgnoringBlockTriggers() { return true; }
    }
}
