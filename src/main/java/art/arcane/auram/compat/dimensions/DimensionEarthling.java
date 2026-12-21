package art.arcane.auram.compat.dimensions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.*;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionEarthling {
    private static final List<Strike> STORMS = new ArrayList<>();
    private static final Map<ServerPlayer, Brace> BRACES = new WeakHashMap<>();
    private static LightningBolt striking;

    private static final class Strike {
        final LightningBolt bolt;
        final long deadline;
        ServerPlayer owner;
        BlockPos rod;

        Strike(LightningBolt bolt) {
            this.bolt = bolt;
            deadline = bolt.level().getGameTime() + 60;
        }
    }

    record Brace(BlockPos center, Vec3 normal, int rank, long expires) {
        boolean protects(Vec3 origin, BlockPos pos, boolean occupied) {
            Vec3 relative = pos.getCenter().subtract(center.getCenter());
            if (rank == 3) return occupied && Math.abs(relative.x) <= 3 && Math.abs(relative.y) <= 3 && Math.abs(relative.z) <= 3;
            double along = relative.dot(normal);
            return origin.subtract(center.getCenter()).dot(normal) > 0 && along <= 0 && along >= -5
                    && Math.abs(relative.y) <= 2 && relative.subtract(normal.scale(along)).horizontalDistanceSqr() <= 4;
        }
    }

    private DimensionEarthling() {}

    static void install() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, DimensionEarthling::forecast);
        bus.addListener(DimensionEarthling::weather);
        bus.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) STORMS.removeIf(strike -> strike.bolt.level() == level);
        });
        bus.addListener(EventPriority.LOWEST, DimensionEarthling::blast);
        DimensionEffects.track(player -> {
            var brace = BRACES.get(player);
            if (brace != null && !valid(player, brace)) BRACES.remove(player);
        }, player -> {
            BRACES.remove(player);
            for (var strike : STORMS) {
                if (strike.owner == player) {
                    strike.owner = null;
                    strike.rod = null;
                }
            }
        });
        action(TRAIL_RATIONS, (player, rank) -> rank == 3 && incoming(player) != null && rod(player) != null
                ? "Ground lightning · Free" : null, (player, rank) -> {
            var strike = incoming(player);
            var rod = rod(player);
            if (strike == null || rod == null || rank < 3) return;
            strike.owner = player;
            strike.rod = rod;
            tell(player, "Grounding strike at " + rod.toShortString());
        });
        action(DEEP_DELVER, (player, rank) -> stone(player) != null ? "Sound stone · No wear · 2s" : null, DimensionEarthling::sound);
        action(BLAST_COVER, (player, rank) -> {
            if (rank < 2) return null;
            var pos = aim(player, BLAST_COVER, 5);
            if (pos == null) return null;
            if (rank == 3 && player.isShiftKeyDown()) return "Brace occupied shelter · 60s · Free";
            return player.level().getBlockState(pos).is(BlockTags.DOORS) ? "Brace doorway · 60s · Free" : null;
        }, (player, rank) -> {
            var center = aim(player, BLAST_COVER, 5);
            if (center == null) return;
            int mode = rank == 3 && player.isShiftKeyDown() ? 3 : 2;
            var brace = new Brace(center, forward(player), mode, player.level().getGameTime() + 1200);
            if (!valid(player, brace)) return;
            BRACES.put(player, brace);
            tell(player, "Braced for one blast at " + center.toShortString());
        });
    }

    private static boolean valid(ServerPlayer player, Brace brace) {
        return player.level().getGameTime() < brace.expires && benefit(player, BLAST_COVER) >= brace.rank
                && permits(player, BLAST_COVER, brace.center.getCenter()) && (brace.rank == 3
                ? !player.level().isEmptyBlock(brace.center) : player.level().getBlockState(brace.center).is(BlockTags.DOORS));
    }

    private static void blast(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getAffectedBlocks().isEmpty()) return;
        var origin = event.getExplosion().getPosition();
        for (var player : level.players()) {
            if (event.getExplosion().getDirectSourceEntity() instanceof Creeper && player.distanceToSqr(origin) <= 64
                    && player.isBlocking() && benefit(player, BLAST_COVER) > 0) {
                var shield = new Brace(player.blockPosition(), forward(player), 1, 0);
                event.getAffectedBlocks().removeIf(pos -> shield.protects(origin, pos, false) && permits(player, BLAST_COVER, pos.getCenter()));
            }
            var brace = BRACES.get(player);
            if (brace == null || !valid(player, brace)) continue;
            boolean occupied = brace.rank == 3 && level.players().stream().anyMatch(guest -> guest.isAlive() && !guest.isSpectator()
                    && new AABB(brace.center).inflate(3).contains(guest.position()));
            if (event.getAffectedBlocks().removeIf(pos -> brace.protects(origin, pos, occupied) && permits(player, BLAST_COVER, pos.getCenter()))) {
                BRACES.remove(player);
                tell(player, "Brace stopped a blast.");
            }
        }
    }

    private static void forecast(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof LightningBolt bolt) || bolt == striking || bolt.getCause() != null
                || !(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk()) return;
        boolean delay = false;
        for (var player : level.players()) {
            if (bolt.distanceToSqr(player) > 1024) continue;
            int rank = benefit(player, TRAIL_RATIONS);
            if (rank == 0 || !permits(player, TRAIL_RATIONS, bolt.position())) continue;
            delay = true;
            player.playNotifySound(SoundEvents.TRIDENT_THUNDER, SoundSource.WEATHER, 0.6F, 1.7F);
            var roof = rank >= 2 ? roof(player) : null;
            tell(player, "Lightning in 3s: " + bolt.blockPosition().toShortString() + (roof == null ? "" : " · Roof: " + roof.toShortString()));
            if (roof != null && TRAIL_RATIONS.markers(player)) mark(player, ParticleTypes.HAPPY_VILLAGER, roof.getCenter());
        }
        if (delay) {
            STORMS.add(new Strike(bolt));
            event.setCanceled(true);
        }
    }

    private static BlockPos roof(ServerPlayer player) {
        var level = player.serverLevel();
        var frontier = new ArrayDeque<BlockPos>();
        var seen = new HashSet<BlockPos>();
        frontier.add(player.blockPosition());
        while (!frontier.isEmpty() && seen.size() < 512) {
            var pos = frontier.removeFirst();
            if (!seen.add(pos) || !pos.closerThan(player.blockPosition(), 8.01) || !level.hasChunkAt(pos)
                    || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())
                    || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                    || !permits(player, TRAIL_RATIONS, pos.getCenter())) continue;
            if (!level.canSeeSky(pos.above())) for (int height = 2; height <= 8; height++) {
                var top = pos.above(height);
                if (level.getBlockState(top).isFaceSturdy(level, top, Direction.DOWN)
                        && safe(player, TRAIL_RATIONS, player, Vec3.atBottomCenterOf(pos))) return pos;
            }
            for (var facing : Direction.Plane.HORIZONTAL) {
                var next = pos.relative(facing);
                if (!level.hasChunkAt(next)) continue;
                frontier.add(!level.isEmptyBlock(next) ? next.above() : level.isEmptyBlock(next.below()) ? next.below() : next);
            }
        }
        return null;
    }

    private static Strike incoming(ServerPlayer player) {
        return STORMS.stream().filter(strike -> strike.owner == null && strike.bolt.level() == player.level()
                && strike.bolt.distanceToSqr(player) <= 1024 && permits(player, TRAIL_RATIONS, strike.bolt.position())).findFirst().orElse(null);
    }

    private static BlockPos rod(ServerPlayer player) {
        var pos = aim(player, TRAIL_RATIONS, 16);
        return pos != null && validRod(player, pos) ? pos : null;
    }

    private static boolean validRod(ServerPlayer player, BlockPos pos) {
        return pos.closerToCenterThan(player.position(), 17) && permits(player, TRAIL_RATIONS, pos.getCenter())
                && player.level().getBlockState(pos).is(Blocks.LIGHTNING_ROD) && player.level().canSeeSky(pos.above())
                && player.level().players().stream().noneMatch(guest -> guest != player && pos.closerToCenterThan(guest.position(), 6));
    }

    private static void weather(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || STORMS.isEmpty()) return;
        for (var strike : List.copyOf(STORMS)) {
            var bolt = strike.bolt;
            if (bolt.level() != level) continue;
            if (strike.deadline > level.getGameTime()) {
                if (level.getGameTime() % 4 == 0) for (var player : level.players()) {
                    if (bolt.distanceToSqr(player) <= 1024 && benefit(player, TRAIL_RATIONS) > 0 && TRAIL_RATIONS.markers(player)
                            && permits(player, TRAIL_RATIONS, bolt.position())) {
                        mark(player, ParticleTypes.ELECTRIC_SPARK, bolt.position().add(0, 1, 0));
                    }
                }
                continue;
            }
            STORMS.remove(strike);
            if (!level.hasChunkAt(bolt.blockPosition())) continue;
            var owner = strike.owner;
            if (owner != null && owner.level() == level && benefit(owner, TRAIL_RATIONS) == 3
                    && permits(owner, TRAIL_RATIONS, bolt.position()) && validRod(owner, strike.rod)) {
                bolt.moveTo(Vec3.atBottomCenterOf(strike.rod.above()));
            }
            striking = bolt;
            try {
                level.addFreshEntity(bolt);
            } finally {
                striking = null;
            }
        }
    }

    private static BlockPos stone(ServerPlayer player) {
        if (!player.getMainHandItem().is(ItemTags.PICKAXES)) return null;
        var pos = aim(player, DEEP_DELVER, 5);
        if (pos == null) return null;
        var state = player.level().getBlockState(pos);
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER) || state.is(Blocks.END_STONE) ? pos : null;
    }

    enum Space { SOLID, WATER, LAVA, CAVE, UNKNOWN }
    record Opening(BlockPos pos, Space type) {}

    static Opening probe(BlockPos start, Function<BlockPos, Space> sample) {
        for (int depth = 1; depth <= 16; depth++) {
            var pos = start.below(depth);
            var type = sample.apply(pos);
            if (type == Space.UNKNOWN) break;
            if (type != Space.SOLID) return new Opening(pos, type);
        }
        return null;
    }

    private static void sound(ServerPlayer player, int rank) {
        var start = stone(player);
        if (start == null || !DimensionEffects.useCooldown(player, DEEP_DELVER.id.path(), 2)) return;
        var level = player.serverLevel();
        List<Opening> openings = new ArrayList<>();
        for (var pos : BlockPos.betweenClosed(start.offset(-3, 0, -3), start.offset(3, 0, 3))) {
            if (!permits(player, DEEP_DELVER, pos.getCenter())) continue;
            var opening = probe(pos, below -> {
                if (!level.isInWorldBounds(below)) return Space.UNKNOWN;
                var state = level.getBlockState(below);
                if (state.getFluidState().is(FluidTags.LAVA)) return Space.LAVA;
                if (state.getFluidState().is(FluidTags.WATER)) return Space.WATER;
                return state.isAir() && level.isEmptyBlock(below.below()) ? Space.CAVE : Space.SOLID;
            });
            if (opening != null && permits(player, DEEP_DELVER, opening.pos.getCenter())) openings.add(opening);
        }
        openings.sort(Comparator.comparingDouble(open -> open.pos.distSqr(start)));
        if (openings.isEmpty()) {
            tell(player, "No opening within 16 blocks below.");
            return;
        }
        var first = openings.get(0);
        player.playNotifySound(SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.BLOCKS, 1, 2 - (start.getY() - first.pos.getY()) / 12F);
        String label = rank == 1 ? "Opening" : first.type.name();
        if (rank == 3) {
            var shaft = openings.stream().filter(open -> open.type == Space.CAVE && openings.stream().noneMatch(other ->
                    other.type == Space.LAVA && Math.abs(open.pos.getX() - other.pos.getX()) <= 1 && Math.abs(open.pos.getZ() - other.pos.getZ()) <= 1)).findFirst();
            label += shaft.map(open -> " · Shaft: " + open.pos.toShortString()).orElse(" · No clear shaft");
            if (DEEP_DELVER.markers(player)) for (var open : openings) {
                var point = open.pos.atY(start.getY()).above().getCenter();
                mark(player, open.type == Space.LAVA ? ParticleTypes.FLAME : open.type == Space.WATER ? ParticleTypes.DRIPPING_WATER
                        : ParticleTypes.END_ROD, point);
            }
        }
        tell(player, first.pos.toShortString() + " · " + label);
    }
}
