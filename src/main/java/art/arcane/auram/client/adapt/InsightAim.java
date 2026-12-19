package art.arcane.auram.client.adapt;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class InsightAim {
    private InsightAim() {}

    static double score(AABB box, Vec3 eye, Vec3 forward, Vec3 end, double range, boolean retained) {
        if (box.distanceToSqr(eye) > range * range) return Double.POSITIVE_INFINITY;
        if (box.contains(eye)) return -2.0D;
        var direct = box.clip(eye, end);
        if (direct.isPresent()) return -2.0D + eye.distanceTo(direct.get()) / range;

        double depth = box.getCenter().subtract(eye).dot(forward);
        if (depth <= 0D) return Double.POSITIVE_INFINITY;
        depth = Math.min(depth, range);
        double x = eye.x + forward.x * depth;
        double y = eye.y + forward.y * depth;
        double z = eye.z + forward.z * depth;
        double dx = x - Mth.clamp(x, box.minX, box.maxX);
        double dy = y - Mth.clamp(y, box.minY, box.maxY);
        double dz = z - Mth.clamp(z, box.minZ, box.maxZ);
        double miss = Math.sqrt(dx * dx + dy * dy + dz * dz);
        // Pick within roughly three degrees of the bounds and keep a slightly wider margin
        // for the current target so movement near the edge does not repeatedly close the HUD.
        double tolerance = 0.10D + depth * (retained ? 0.071D : 0.052D);
        if (miss > tolerance) return Double.POSITIVE_INFINITY;
        return miss / (depth + 1D) + 0.005D * depth / range - (retained ? 0.012D : 0D);
    }
}
