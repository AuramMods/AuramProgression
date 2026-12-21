package art.arcane.auramprogression.visibility;

import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

public record VisibilityShape(Kind kind, UUID owner, Vec3 start, Vec3 end, float radius, int rank, long expires,
                              String adaptationId, boolean shared) {
    public enum Kind { ASH, VENT, WINDBREAK, CLEAR, CONE }

    public static final int ASH_TICKS = 60;
    public static final int VENT_RANGE = 8;
    public static final float NOZZLE = 0.45F;
    public static final int MAX_VENTS = 8;
    public static final int MAX_LANES = 16;
    public static final int MAX_CUTS = MAX_VENTS + MAX_LANES;

    public VisibilityShape(Kind kind, UUID owner, Vec3 start, Vec3 end, float radius, int rank, long expires) {
        this(kind, owner, start, end, radius, rank, expires, "", kind != Kind.WINDBREAK);
    }

    public boolean lane() {
        return kind == Kind.CLEAR || kind == Kind.CONE;
    }

    public boolean visibleTo(UUID viewer) {
        return shared || owner.equals(viewer);
    }

    public float startRadius() {
        return kind == Kind.VENT || kind == Kind.CONE ? Math.min(NOZZLE, radius) : radius;
    }

    static VisibilityShape lane(Kind kind, UUID owner, String id, Vec3 start, Vec3 end, Vec3 clipped, float radius,
                                int rank, long expires, boolean shared) {
        if (kind == Kind.CONE && radius > NOZZLE) {
            radius = NOZZLE + (radius - NOZZLE) * (float) (start.distanceTo(clipped) / start.distanceTo(end));
        }
        return new VisibilityShape(kind, owner, start, clipped, radius, rank, expires, id, shared);
    }

    public static VisibilityShape ash(UUID owner, Vec3 center, int rank, long now) {
        return new VisibilityShape(Kind.ASH, owner, center, center, rank >= 2 ? 3.5F : 2.5F, rank, now + ASH_TICKS);
    }

    public static VisibilityShape vent(UUID owner, Vec3 start, Vec3 end, int rank, long expires) {
        return new VisibilityShape(Kind.VENT, owner, start, end, NOZZLE + (float) start.distanceTo(end) * 0.10F, rank, expires);
    }

    public boolean contains(Vec3 point) {
        if (kind == Kind.ASH) return start.distanceToSqr(point) <= radius * radius;
        Vec3 axis = end.subtract(start);
        double lengthSquared = axis.lengthSqr();
        if (lengthSquared < 1.0E-8) return false;
        Vec3 relative = point.subtract(start);
        double along = relative.dot(axis) / lengthSquared;
        if (along < -1.0E-8 || along > 1 + 1.0E-8) return false;
        double width = startRadius() + (radius - startRadius()) * along;
        return relative.subtract(axis.scale(along)).lengthSqr() <= width * width;
    }

    public static boolean cleared(List<VisibilityShape> fields, Vec3 point, boolean sand) {
        for (var field : fields) {
            if ((field.kind == Kind.VENT || (sand ? field.kind == Kind.WINDBREAK : field.lane())) && field.contains(point)) return true;
        }
        return false;
    }

    public static boolean blocks(List<VisibilityShape> fields, UUID target, Vec3 from, Vec3 to, long now) {
        for (var cloud : fields) {
            if (cloud.kind != Kind.ASH || now >= cloud.expires) continue;
            if (!cloud.owner.equals(target) && (cloud.rank < 2 || !cloud.contains(to))) continue;
            Vec3 ray = to.subtract(from);
            double distance = ray.length();
            if (distance < 1.0E-6) continue;
            Vec3 direction = ray.scale(1.0 / distance);
            Vec3 center = cloud.start.subtract(from);
            double midpoint = center.dot(direction);
            double chordSquared = cloud.radius * cloud.radius - (center.lengthSqr() - midpoint * midpoint);
            if (chordSquared <= 0) continue;
            double halfChord = Math.sqrt(chordSquared);
            double first = Math.max(0, midpoint - halfChord);
            double last = Math.min(distance, midpoint + halfChord);
            if (first >= last) continue;
            if (!covered(fields, from, direction, first, last, now)) return true;
        }
        return false;
    }

    private static boolean covered(List<VisibilityShape> fields, Vec3 origin, Vec3 direction, double first, double last, long now) {
        Vec3 end = origin.add(direction.scale(last));
        for (int pass = 0; pass < fields.size(); pass++) {
            Vec3 point = origin.add(direction.scale(first));
            double furthest = first;
            for (var cut : fields) {
                if (!cut.shared || (cut.kind != Kind.VENT && !cut.lane()) || now >= cut.expires || !cut.contains(point)) continue;
                if (cut.contains(end)) return true;
                double inside = first;
                double outside = last;
                for (int step = 0; step < 16; step++) {
                    double middle = (inside + outside) * 0.5;
                    if (cut.contains(origin.add(direction.scale(middle)))) inside = middle;
                    else outside = middle;
                }
                furthest = Math.max(furthest, outside);
            }
            if (furthest <= first) return false;
            first = furthest;
        }
        return false;
    }
}
