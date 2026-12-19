package art.arcane.auram.client.adapt;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class InsightAimTest {
    private static final Vec3 EYE = new Vec3(0D, 1.6D, 0D);
    private static final Vec3 FORWARD = new Vec3(0D, 0D, 1D);
    private static final double RANGE = 24D;

    @Test
    public void distantEntitiesGetMoreRoomForTheSameWorldSpaceMiss() {
        assertTrue(Double.isFinite(score(box(0.55D, 20D), false)));
        assertFalse(Double.isFinite(score(box(0.55D, 4D), false)));
        assertFalse(Double.isFinite(score(box(3D, 20D), false)));
    }

    @Test
    public void aMovingTargetCanStayFocusedNearTheEdgeOfTheAimWindow() {
        AABB edge = box(1.3D, 20D);
        assertFalse(Double.isFinite(score(edge, false)));
        assertTrue(Double.isFinite(score(edge, true)));
    }

    @Test
    public void theNearestDirectHitWinsOverDistantHitsAndRetainedNearMisses() {
        double near = score(box(-0.25D, 5D), false);
        double far = score(box(-0.25D, 20D), false);
        assertTrue(near < far);
        assertTrue(far < score(box(0.55D, 20D), true));
    }

    @Test
    public void targetsBehindThePlayerOrPastTheRangeNeverQualify() {
        assertFalse(Double.isFinite(score(box(-0.25D, -4D), true)));
        assertFalse(Double.isFinite(score(box(-0.25D, 25D), true)));
    }

    private static AABB box(double x, double depth) {
        return new AABB(x, 0D, depth, x + 0.5D, 1.8D, depth + 0.5D);
    }

    private static double score(AABB box, boolean retained) {
        return InsightAim.score(box, EYE, FORWARD, EYE.add(FORWARD.scale(RANGE)), RANGE, retained);
    }
}
