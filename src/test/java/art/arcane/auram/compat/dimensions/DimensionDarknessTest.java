package art.arcane.auram.compat.dimensions;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.util.List;

import static art.arcane.auram.compat.dimensions.DimensionSonic.covers;
import static org.junit.Assert.*;

public class DimensionDarknessTest {
    @Test
    public void shadeIsLocalUntilStretchedAndNeverHidesCloseCombat() {
        var center = Vec3.ZERO;
        var patch = new DimensionVeil.Patch(center, center, false, 600);
        assertTrue(patch.hides(center, true, 37, 599));
        assertFalse(patch.hides(center, false, 37, 599));
        assertFalse(patch.hides(center, true, 36, 599));
        assertFalse(patch.hides(center, true, 37, 600));
        var crossing = new DimensionVeil.Patch(center, new Vec3(12, 0, 0), true, 600);
        assertTrue(crossing.hides(new Vec3(6, 0, 2), false, 100, 10));
        assertFalse(crossing.hides(new Vec3(6, 0, 3), false, 100, 10));
        assertFalse(crossing.hides(new Vec3(16, 0, 0), true, 100, 10));
    }

    @Test
    public void singleCatchAndWholeCrossingHaveDifferentBudgets() {
        assertTrue(DimensionSound.recording(false, 0, 0));
        assertFalse(DimensionSound.recording(false, 1, 100));
        assertTrue(DimensionSound.recording(true, 15, 1));
        assertFalse(DimensionSound.recording(true, 16, 1));
        assertFalse(DimensionSound.recording(true, 1, 0));
        var end = new Vec3(12, 0, 0);
        assertEquals(end, DimensionSound.destination(Vec3.ZERO, end, 0, 0));
        assertEquals(new Vec3(3, 0, 0), DimensionSound.destination(Vec3.ZERO, end, 8, 2));
    }

    @Test
    public void timedBlockSplitsOnlyTheIncomingRay() {
        var facing = new Vec3(0, 0, 1);
        var source = facing.scale(10);
        for (int ticks = 0; ticks <= 12; ticks++) assertEquals(ticks >= 5 && ticks <= 10, covers(1, ticks, facing, source, Vec3.ZERO, true));
        assertFalse(covers(0, 7, facing, source, Vec3.ZERO, true));
        assertFalse(covers(3, 7, facing.reverse(), source, Vec3.ZERO, true));
        assertFalse(covers(1, 7, facing, source, facing.reverse(), false));
        assertTrue(covers(2, 7, facing, source, facing.scale(-5), false));
        assertFalse(covers(3, 7, facing, source, facing.scale(-6), false));
        assertFalse(covers(3, 7, facing, source, facing, false));
        assertFalse(covers(3, 7, facing, source, new Vec3(2, 0, -2), false));
        var split = new DimensionSonic.Impulse(10, facing.scale(2.5));
        assertTrue(split.matches(10, facing.scale(2.5)));
        assertFalse(split.matches(10, facing));
        assertFalse(split.matches(11, facing.scale(2.5)));
    }

    @Test
    public void echoFramePreservesWallsOpeningsAndAnonymousMotion() {
        var ranges = DimensionEcho.survey(direction -> direction.z < -0.8 ? 15 : direction.x > 0.8 ? 2.75 : 0);
        assertEquals(48, ranges[0]);
        assertEquals(11, ranges[DimensionEcho.RAYS / 4]);
        assertEquals(0, ranges[DimensionEcho.RAYS / 2]);
        var frame = new DimensionEcho.Frame(ResourceLocation.parse("deeperdarker:otherside"), new Vec3(5, -40, 3), ranges, List.of(new Vec3(9, -40, 3)));
        var packet = new FriendlyByteBuf(Unpooled.buffer());
        frame.write(packet);
        var client = DimensionEcho.Frame.read(packet);
        assertEquals(0, packet.readableBytes());
        packet.release();
        assertEquals(frame.dimension(), client.dimension());
        assertEquals(frame.origin(), client.origin());
        assertArrayEquals(ranges, client.ranges());
        assertEquals(frame.movement(), client.movement());
    }
}
