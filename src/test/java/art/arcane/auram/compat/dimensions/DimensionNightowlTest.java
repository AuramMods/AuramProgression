package art.arcane.auram.compat.dimensions;

import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.*;

public class DimensionNightowlTest {
    @Test
    public void nagaDashCurvesThenReturnsToItsInitialHeading() {
        float yaw = 0;
        Vec3 point = Vec3.ZERO;
        for (int step = 0; step < 8; step++) {
            yaw = DimensionNightowl.turn(yaw, -90, 1, step);
            point = point.add(Vec3.directionFromRotation(0, yaw));
        }
        assertEquals(0, yaw, 0.01);
        assertTrue(point.x < -1 && point.z > 7);
        assertEquals(35, DimensionNightowl.turn(0, 100, 2, 1), 0.01);
        assertEquals(182, DimensionNightowl.turn(179, -178, 3, 4), 0.01);
    }

    @Test
    public void adjacentScalesFormAnUnbrokenBarrier() {
        var scale = DimensionNightowl.wall(Vec3.ZERO);
        assertTrue(scale.intersects(DimensionNightowl.wall(new Vec3(1, 0, 0))));
        assertTrue(scale.intersects(DimensionNightowl.wall(new Vec3(0.71, 0, -0.71))));
        assertFalse(scale.intersects(DimensionNightowl.wall(new Vec3(0, 3, 0))));
    }

    @Test
    public void mantleCatchesFrostedOrHalfTheFreezeMeter() {
        assertTrue(DimensionNightowl.captures(0, 140, true));
        assertFalse(DimensionNightowl.captures(69, 140, false));
        assertTrue(DimensionNightowl.captures(70, 140, false));
    }

    @Test
    public void onlyLivingWoundedPlayersRaiseMirrors() {
        assertEquals(0, DimensionMirrors.count(3, 0, 20));
        assertEquals(0, DimensionMirrors.count(0, 4, 20));
        assertEquals(0, DimensionMirrors.count(3, 8.1F, 20));
        assertEquals(1, DimensionMirrors.count(1, 8, 20));
        assertEquals(1, DimensionMirrors.count(2, 16, 40));
        assertEquals(3, DimensionMirrors.count(3, 8, 20));
    }
}
