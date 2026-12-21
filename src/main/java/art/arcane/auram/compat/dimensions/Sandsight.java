package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.auramprogression.visibility.VisibilityShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

final class Sandsight {
    static final int RANGE = 16;
    static final int RADIUS = 3;
    static final int REFRESH = 4;
    static final int LIFETIME = REFRESH * 2;

    enum Cell { OPEN, SOLID, BLOCKED }

    @FunctionalInterface
    interface Terrain {
        Cell at(BlockPos pos);
    }

    record Storm(Vec3 wind, boolean nativeStorm, boolean dust) {}
    record Survey(BlockPos cover, BlockPos lee, Direction downwind) {
        static final Survey EMPTY = new Survey(null, null, null);
    }

    private Sandsight() {}

    static void addStats(int level, StatLines lines) {
        var perk = DimensionAdaptations.Perk.SANDSIGHT;
        lines.addLore("I: " + perk.stat);
        if (level >= 2) lines.addLore("II: Read the wind and find shelter behind a wall or dune.");
        if (level >= 3) lines.addLore("III: Lead your team in a windbreak 16 blocks long and 6 wide.");
        lines.addLore("Unlock: " + perk.description);
        lines.addLore("Automatic in blowing sand. Turn off or hide directions in Adapt.");
        if (level >= 3) {
            lines.addLore("Tap Adapt action to raise or lower the windbreak.");
            lines.addLore("Raise: /sandsight lead. Lower or leave: /sandsight stop.");
            lines.addLore("Join: /sandsight follow <leader>. Stay downwind.");
        }
        lines.addLore("No item cost. No cooldown.");
    }

    static Storm storm(float[] sample, boolean nativeStorm, boolean exposed) {
        boolean known = sample != null && sample.length == 3 && Float.isFinite(sample[0])
                && Float.isFinite(sample[1]) && Float.isFinite(sample[2]);
        boolean dust = known && exposed && sample[0] > 0.035F;
        if (!nativeStorm && !dust) return null;
        Vec3 wind = known ? new Vec3(sample[1], 0, sample[2]).normalize() : Vec3.ZERO;
        return new Storm(wind, nativeStorm, dust);
    }

    static VisibilityShape windbreak(UUID owner, Vec3 eye, Vec3 wind, long now, Terrain terrain) {
        if (wind.lengthSqr() == 0) return null;
        Vec3 end = eye.add(wind.scale(RANGE));
        Vec3 start = eye.add(wind.scale(1.0E-5));
        Vec3 stop = BlockGetter.traverseBlocks(start, end, terrain, (world, pos) -> {
            if (world.at(pos) == Cell.OPEN) return null;
            var box = new AABB(pos);
            return box.contains(start) ? eye : box.clip(eye, end).orElse(end);
        }, world -> end);
        if (eye.distanceToSqr(stop) < 0.01) return null;
        return new VisibilityShape(VisibilityShape.Kind.WINDBREAK, owner, eye, stop,
                RADIUS, 3, now + LIFETIME);
    }

    static boolean inRange(VisibilityShape wake, Vec3 eye) {
        return wake.contains(eye) && wake.start().distanceToSqr(eye) <= RANGE * RANGE;
    }

    static boolean inside(VisibilityShape wake, Vec3 eye, Terrain terrain) {
        return inRange(wake, eye) && clear(terrain, wake.start(), eye);
    }

    private static boolean clear(Terrain terrain, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, terrain,
                (world, pos) -> world.at(pos) == Cell.OPEN ? null : Boolean.FALSE, world -> true);
    }

    static Survey survey(Terrain terrain, Vec3 eye, float yaw, int rank, Vec3 wind) {
        if (rank <= 0) return Survey.EMPTY;
        Direction downwind = rank >= 2 && wind.lengthSqr() > 0 ? Direction.getNearest(wind.x, 0, wind.z) : null;
        BlockPos cover = null;
        BlockPos lee = null;
        for (int ray = -4; ray <= 4; ray++) {
            Vec3 end = eye.add(Vec3.directionFromRotation(0, yaw + ray * 10).scale(RANGE));
            BlockPos hit = BlockGetter.traverseBlocks(eye, end, terrain,
                    (world, pos) -> world.at(pos) == Cell.OPEN ? null : pos.immutable(), world -> null);
            if (hit == null || terrain.at(hit) != Cell.SOLID || terrain.at(hit.below()) != Cell.SOLID) continue;
            if (cover == null || hit.distToCenterSqr(eye) < cover.distToCenterSqr(eye)) cover = hit;
            if (downwind == null) continue;
            BlockPos sheltered = hit.relative(downwind);
            if (sheltered.distToCenterSqr(eye) <= RANGE * RANGE && terrain.at(sheltered) == Cell.OPEN
                    && terrain.at(sheltered.below()) == Cell.OPEN && terrain.at(sheltered.below(2)) == Cell.SOLID
                    && clear(terrain, eye, Vec3.atCenterOf(sheltered))
                    && (lee == null || sheltered.distToCenterSqr(eye) < lee.distToCenterSqr(eye))) {
                lee = sheltered;
            }
        }
        return new Survey(cover, lee, downwind);
    }
}
