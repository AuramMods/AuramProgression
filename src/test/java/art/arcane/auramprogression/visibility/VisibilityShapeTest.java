package art.arcane.auramprogression.visibility;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.Assert.*;

public class VisibilityShapeTest {
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID FRIEND = UUID.randomUUID();
    private static final Vec3 OBSERVER = new Vec3(-4, 65, 0);
    private static final Vec3 CENTER = new Vec3(0, 65, 0);
    private static final Vec3 BEYOND = new Vec3(4, 65, 0);

    @Test
    public void onlyRenewableVentsWaitForAnInFlightRefresh() {
        var held = VisibilityShape.vent(OWNER, OBSERVER, BEYOND, 3, 160);
        assertFalse(VisibilityClient.timedOut(held, 160));
        assertFalse(VisibilityClient.timedOut(held, 161));
        assertTrue(VisibilityClient.timedOut(held, 162));
        assertTrue(VisibilityClient.timedOut(VisibilityShape.vent(OWNER, OBSERVER, BEYOND, 2, 160), 160));
        assertTrue(VisibilityClient.timedOut(VisibilityShape.ash(OWNER, CENTER, 3, 100), 160));
    }

    @Test
    public void missingWakeAndUnusedCutEndpointsHaveZeroRadius() {
        for (boolean start : List.of(true, false)) {
            var endpoint = VisibilityUniforms.point(null, start);
            assertArrayEquals(new float[4], new float[]{endpoint.x, endpoint.y, endpoint.z, endpoint.w}, 0f);
        }
    }

    @Test
    public void masterworkCannotGrantAPurchaseOrAnExtraAction() {
        assertEquals(0, VisibilityAccess.capped(0, 3));
        assertEquals(0, VisibilityAccess.capped(3, 0));
        assertEquals(1, VisibilityAccess.capped(1, 2));
        assertEquals(2, VisibilityAccess.capped(3, 2));
        assertEquals(3, VisibilityAccess.capped(5, 5));
    }

    @Test
    public void ashIntersectsOnlyTheEyeSegmentForExactlyThreeSeconds() {
        var fields = List.of(VisibilityShape.ash(OWNER, CENTER, 1, 100));
        assertFalse(VisibilityShape.blocks(List.of(), OWNER, OBSERVER, CENTER, 100));
        assertTrue(VisibilityShape.blocks(fields, OWNER, OBSERVER, CENTER, 100));
        assertTrue(VisibilityShape.blocks(fields, OWNER, OBSERVER, BEYOND, 159));
        assertFalse(VisibilityShape.blocks(fields, OWNER, OBSERVER, CENTER, 160));
        assertFalse(VisibilityShape.blocks(fields, FRIEND, OBSERVER, CENTER, 101));
        assertFalse(VisibilityShape.blocks(fields, OWNER, OBSERVER, OBSERVER.add(1, 0, 0), 101));
        assertFalse(VisibilityShape.blocks(fields, OWNER, OBSERVER.add(0, 0, 2.5), BEYOND.add(0, 0, 2.5), 101));
        assertTrue(VisibilityShape.blocks(fields, OWNER, OBSERVER.add(0, 0, 2.49), BEYOND.add(0, 0, 2.49), 101));
    }

    @Test
    public void widerCloudCoversNearbyPlayersUntilTheJetCutsTheWholeSightLine() {
        for (int rank : List.of(2, 3)) {
            var cloud = VisibilityShape.ash(OWNER, CENTER, rank, 0);
            var lane = VisibilityShape.vent(FRIEND, OBSERVER, BEYOND, 1, 20);
            var target = CENTER.add(3, 0, 0);
            assertTrue(VisibilityShape.blocks(List.of(cloud), FRIEND, OBSERVER, target, 1));
            assertFalse(VisibilityShape.blocks(List.of(cloud), FRIEND, OBSERVER, BEYOND, 1));
            assertFalse(VisibilityShape.blocks(List.of(cloud, lane), FRIEND, OBSERVER, target, 19));
            assertTrue(VisibilityShape.blocks(List.of(cloud, lane), FRIEND, OBSERVER, target, 20));
            assertTrue(VisibilityShape.blocks(List.of(cloud, lane), OWNER, OBSERVER.add(0, 0, 2), CENTER, 19));
            assertTrue(VisibilityShape.blocks(List.of(cloud, lane, VisibilityShape.ash(OWNER,
                    BEYOND.add(3, 0, 0), 1, 0)), OWNER, OBSERVER, BEYOND.add(4, 0, 0), 19));
        }
    }

    @Test
    public void clippedAndOverlappingJetsMustLeaveNoGap() {
        var cloud = VisibilityShape.ash(OWNER, CENTER, 1, 0);
        var first = VisibilityShape.vent(FRIEND, OBSERVER, CENTER, 2, 20);
        assertTrue(VisibilityShape.blocks(List.of(cloud, first), OWNER, OBSERVER, BEYOND, 1));
        for (double offset : List.of(-0.5, 0.0, 0.01)) {
            var second = VisibilityShape.vent(OWNER, CENTER.add(offset, 0, 0), BEYOND, 3, 30);
            assertEquals(offset > 0, VisibilityShape.blocks(List.of(second, cloud, first), OWNER, OBSERVER, BEYOND, 1));
            assertTrue(VisibilityShape.blocks(List.of(second, cloud, first), OWNER, OBSERVER, BEYOND, 20));
        }
    }

    @Test
    public void diagonalJetWidensAndPrivateWindbreakOnlyCutsSand() {
        var end = CENTER.add(4.8, 6.4, 0);
        var lane = VisibilityShape.vent(OWNER, CENTER, end, 1, 50);
        assertTrue(lane.contains(CENTER.add(0, 0, 0.44)));
        assertFalse(lane.contains(CENTER.add(0, 0, 0.46)));
        assertFalse(lane.contains(CENTER.add(-0.01, 0, 0)));
        assertTrue(lane.contains(end.add(0, 0, 1.24)));
        assertFalse(lane.contains(end.add(0, 0, 1.26)));
        assertFalse(lane.contains(end.add(0.01, 0, 0)));
        var wake = new VisibilityShape(VisibilityShape.Kind.WINDBREAK, FRIEND, OBSERVER, BEYOND, 3, 3, 50);
        assertTrue(VisibilityShape.cleared(List.of(wake), CENTER, true));
        assertFalse(VisibilityShape.cleared(List.of(wake), CENTER, false));
        assertTrue(VisibilityShape.blocks(List.of(wake, VisibilityShape.ash(OWNER, CENTER, 2, 0)), OWNER, OBSERVER, BEYOND, 1));
    }

    @Test
    public void personalClearsNeverExposeTheOwnerToMobSightOrPartSand() {
        var cloud = VisibilityShape.ash(OWNER, CENTER, 1, 100);
        for (boolean shared : List.of(false, true)) {
            var lane = VisibilityShape.lane(VisibilityShape.Kind.CLEAR, OWNER, "auram:umbral/gloam_sight",
                    OBSERVER, BEYOND, BEYOND, 1, 2, 125, shared);
            assertTrue(lane.visibleTo(OWNER));
            assertEquals(shared, lane.visibleTo(FRIEND));
            assertTrue(VisibilityShape.cleared(List.of(lane), CENTER, false));
            assertFalse(VisibilityShape.cleared(List.of(lane), CENTER, true));
            assertEquals(!shared, VisibilityShape.blocks(List.of(cloud, lane), OWNER, OBSERVER, BEYOND, 124));
            assertTrue(VisibilityShape.blocks(List.of(cloud, lane), OWNER, OBSERVER, BEYOND, 125));
        }
    }

    @Test
    public void clippedBreathRetainsItsSlopeAndRejectsInvalidGeometry() {
        var cone = VisibilityShape.lane(VisibilityShape.Kind.CONE, OWNER, "auram:hellscape/cinder_stomach",
                OBSERVER, BEYOND, CENTER, 2.45F, 2, 32, true);
        assertEquals(1.45F, cone.radius(), 0.0001);
        assertFalse(cone.contains(OBSERVER.add(0, 0, 0.46)));
        assertTrue(cone.contains(CENTER.add(0, 0, 1.44)));
        assertFalse(cone.contains(CENTER.add(0.01, 0, 0)));
        assertTrue(VisibilityFields.validLane(CENTER, OBSERVER, BEYOND, 2, 2.45F, 32));
        assertFalse(VisibilityFields.validLane(CENTER, OBSERVER, OBSERVER, 2, 1, 1));
        assertFalse(VisibilityFields.validLane(CENTER, OBSERVER, BEYOND.add(9, 0, 0), 2, 1, 1));
        assertFalse(VisibilityFields.validLane(CENTER, OBSERVER, BEYOND, 2, Float.NaN, 1));
        assertFalse(VisibilityFields.validLane(CENTER, OBSERVER, BEYOND, 2, 1, 0));
        assertFalse(VisibilityFields.validLane(CENTER, OBSERVER, BEYOND, 4, 1, 20));
    }

    @Test
    public void frameCarriesTheSameGeometryOwnersAndDeadlinesToBothRenderPaths() {
        var world = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        var frame = new VisibilityNetwork.Frame(world, 125, List.of(VisibilityShape.ash(OWNER, CENTER, 2, 100),
                VisibilityShape.vent(FRIEND, OBSERVER, BEYOND, 3, 129),
                VisibilityShape.lane(VisibilityShape.Kind.CLEAR, OWNER, "auram:nightowl/dusk_hunter", OBSERVER,
                        CENTER, CENTER, 1, 1, 130, false),
                VisibilityShape.lane(VisibilityShape.Kind.CONE, FRIEND, "auram:hellscape/cinder_stomach", CENTER,
                        BEYOND, BEYOND, 2, 3, 150, true)));
        for (var sent : List.of(frame, new VisibilityNetwork.Frame(world, 160, List.of()))) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                sent.write(buffer);
                assertEquals(sent, VisibilityNetwork.Frame.read(buffer));
                assertEquals(0, buffer.readableBytes());
            } finally {
                buffer.release();
            }
        }
    }
}
