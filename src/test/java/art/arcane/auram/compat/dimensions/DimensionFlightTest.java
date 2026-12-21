package art.arcane.auram.compat.dimensions;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.util.UUID;

import static art.arcane.auram.compat.dimensions.DimensionPearls.Brake.*;
import static art.arcane.auram.compat.dimensions.DimensionPearls.choice;
import static org.junit.Assert.*;

public class DimensionFlightTest {
    @Test
    public void syncedCloudAndLavaFootingRespectOwnerDirectionAndExpiry() {
        var leader = UUID.randomUUID();
        var follower = UUID.randomUUID();
        for (boolean lava : new boolean[]{true, false}) {
            for (int rank = 1; rank <= 3; rank++) {
                var tile = new DimensionPlatforms.Tile(leader, new BlockPos(-2, 20, 4), lava, rank, 100);
                var packet = new FriendlyByteBuf(Unpooled.buffer());
                tile.write(packet);
                var synced = DimensionPlatforms.Tile.read(packet);
                packet.release();
                assertEquals(tile, synced);
                assertTrue(synced.supports(leader, 99, 21));
                assertEquals(rank == 3, synced.supports(follower, 99, 21));
                assertFalse(synced.supports(leader, 99, 20.5));
                assertFalse(synced.supports(leader, 100, 21));
            }
        }
    }

    @Test
    public void pathCannotJumpOrClimbAndGustRequiresAnActualTurn() {
        var last = new BlockPos(3, 70, 0);
        assertTrue(DimensionHeavenly.nextCloud(last, last.east().north()));
        assertFalse(DimensionHeavenly.nextCloud(last, last));
        assertFalse(DimensionHeavenly.nextCloud(last, last.west(2)));
        assertFalse(DimensionHeavenly.nextCloud(last, last.east().above()));
        var wind = new Vec3(-1, 0, 0);
        assertFalse(DimensionHeavenly.intoWind(new Vec3(0, 0, 1), wind, 2));
        assertFalse(DimensionHeavenly.intoWind(wind, wind, 2));
        assertTrue(DimensionHeavenly.intoWind(wind.reverse(), wind, 30));
        assertFalse(DimensionHeavenly.intoWind(wind.reverse(), wind, 31));
    }

    @Test
    public void safeModeDoesNotStealRecallOrNormalRelease() {
        assertEquals(RECALL, choice(1, true, -80, false));
        assertEquals(SUSPEND, choice(2, true, -80, false));
        assertEquals(RELEASE, choice(3, true, 0, true));
        assertEquals(SAFE, choice(3, true, -80, true));
        assertEquals(RECALL, choice(3, false, -80, true));
    }

    @Test
    public void levitationCompensatesVanillaAccelerationAndDivesDown() {
        var heading = new Vec3(0, 0, 1);
        for (int amplifier : new int[]{0, 2, 4}) {
            var level = DimensionLevitation.velocity(heading, true, false, amplifier);
            assertEquals(0, level.y + (0.05 * (1 + amplifier) - level.y) * 0.2, 1e-7);
            assertTrue(level.z > 0);
            assertTrue(DimensionLevitation.velocity(heading, false, false, amplifier).y > 0);
            assertTrue(DimensionLevitation.velocity(heading, true, true, amplifier).y < -0.8);
        }
    }

    @Test
    public void risingOutOfTheVoidDoesNotSpendAnAnchorOnOldFallDistance() {
        assertEquals(0, DimensionVoidAnchor.descent(0.5, -0.1, 12), 0);
        assertEquals(0, DimensionVoidAnchor.descent(-0.08, 0.5, 12), 0);
        assertTrue(DimensionVoidAnchor.descent(0, 0, 12) < 0);
        assertTrue(DimensionVoidAnchor.descent(-1, 0, 0) < 0);
    }

    @Test
    public void onlyActualVoidDescentCanRequestARescue() {
        for (int bottom : new int[]{-64, 0}) {
            assertFalse(DimensionVoidAnchor.falling(bottom - 4, bottom, -2));
            assertFalse(DimensionVoidAnchor.falling(bottom - 8, bottom, 0));
            assertFalse(DimensionVoidAnchor.falling(bottom - 8, bottom, 1));
            assertTrue(DimensionVoidAnchor.falling(bottom - 5, bottom, -0.1));
        }
        assertEquals(180, DimensionVoidAnchor.delay(1));
        assertEquals(120, DimensionVoidAnchor.delay(2));
        assertEquals(75, DimensionVoidAnchor.delay(3));
    }
}
