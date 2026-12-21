package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.auramprogression.visibility.VisibilityShape;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static art.arcane.auram.compat.dimensions.Sandsight.Cell.*;
import static org.junit.Assert.*;

public class SandsightTest {
    private static final UUID GUIDE = UUID.randomUUID();
    private static final Vec3 EYE = new Vec3(0.5, 65.5, 0.5);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Vec3 NORTH = new Vec3(0, 0, -1);
    private static final Sandsight.Terrain AIR = pos -> OPEN;
    private static final ResourceLocation ATUM = ResourceLocation.fromNamespaceAndPath("atum", "atum");
    private static final ResourceLocation MARS = ResourceLocation.fromNamespaceAndPath("ad_astra", "mars");

    private static Sandsight.Terrain wall(int distance) {
        return pos -> pos.getZ() == distance || pos.getY() == 63 ? SOLID : OPEN;
    }

    @Test
    public void keepsOriginalPurchaseAndPersonalOasisProofWithTrialPrices() {
        var perk = DimensionAdaptations.Perk.SANDSIGHT;
        assertEquals("auram:arid/caravan_rations", perk.id.toString());
        assertEquals("auram:dimensions/arid/oasis", perk.proof.toString());
        assertEquals(ATUM, perk.realm.level);
        assertEquals("Sandsight", perk.name);
        var config = new DimensionAdaptations.Ranked();
        assertEquals(3, config.maxLevel);
        assertEquals(List.of(3, 3, 4), List.of(1, 2, 3).stream().map(rank ->
                Adaptation.costFor(config.baseCost, config.initialCost, config.costFactor, rank)).toList());
    }

    @Test
    public void currentRankTextIsCumulativeAndExplainsControls() {
        for (int rank = 1; rank <= 3; rank++) {
            var lines = new StatLines();
            Sandsight.addStats(rank, lines);
            String text = String.join(" ", lines.lines());
            assertTrue(text.contains("16 blocks") && text.contains("solid cover") && text.contains("oasis"));
            assertTrue(text.contains("Turn off") && text.contains("No cooldown"));
            assertEquals(rank >= 2, text.contains("shelter"));
            assertEquals(rank >= 3, text.contains("Adapt action") && text.contains("/sandsight follow"));
            assertFalse(text.contains("hunger"));
        }
    }

    @Test
    public void directionsCanBeMutedIndependentlyOfSandsight() {
        var directions = DimensionAdaptations.DIRECTIONS;
        assertEquals("sandsight-directions", directions.id());
        assertNotEquals(CommonPreferences.ENABLED.id(), directions.id());
        assertEquals(CommonPreferences.Toggle.ON, directions.defaultValue());
        assertEquals(CommonPreferences.Toggle.OFF, directions.parse("OFF").orElseThrow());
    }

    @Test
    public void disabledOrUnlearnedRanksCannotBenefitFromMasterwork() {
        assertEquals(0, DimensionAdaptations.rank(3, 0));
        assertEquals(0, DimensionAdaptations.rank(0, 3));
        assertEquals(1, DimensionAdaptations.rank(1, 3));
        assertEquals(2, DimensionAdaptations.rank(3, 2));
        assertEquals(3, DimensionAdaptations.rank(4, 6));
        assertSame(Sandsight.Survey.EMPTY, Sandsight.survey(pos -> { throw new AssertionError(); }, EYE, 0, 0, EAST));
    }

    @Test
    public void weatherRequiresExposedDustOrNativeStormAndDoesNotInventWind() {
        assertNull(Sandsight.storm(null, false, true));
        assertNull(Sandsight.storm(new float[]{0.035F, 1, 0}, false, true));
        assertNull(Sandsight.storm(new float[]{0.9F, Float.NaN, 0}, false, true));
        assertNull(Sandsight.storm(new float[]{0.9F, 0, 1}, false, false));
        var dust = Sandsight.storm(new float[]{0.5F, 0, -0.4F}, false, true);
        assertTrue(dust.dust());
        assertFalse(dust.nativeStorm());
        assertEquals(NORTH, dust.wind());
        var atum = Sandsight.storm(new float[]{0, 0.4F, 0}, true, true);
        assertEquals(EAST, atum.wind());
        assertTrue(atum.nativeStorm());
        assertFalse(atum.dust());
        var still = Sandsight.storm(null, true, true);
        assertEquals(Vec3.ZERO, still.wind());
        assertNull(Sandsight.windbreak(GUIDE, EYE, still.wind(), 0, AIR));
    }

    @Test
    public void firstRankFindsOnlyVisibleSolidCoverThroughSixteenBlocks() {
        var survey = Sandsight.survey(wall(16), EYE, 0, 1, NORTH);
        assertEquals(new BlockPos(0, 65, 16), survey.cover());
        assertEquals(survey.cover(), Sandsight.survey(wall(16), EYE.add(0, 0.12, 0), 0, 1, NORTH).cover());
        assertNull(survey.lee());
        assertNull(survey.downwind());
        assertNull(Sandsight.survey(wall(17), EYE, 0, 3, NORTH).cover());
        assertNull(Sandsight.survey(wall(-2), EYE, 0, 3, NORTH).cover());
        assertNull(Sandsight.survey(pos -> pos.getZ() == 4 && pos.getY() == 65 ? SOLID : OPEN, EYE, 0, 3, NORTH).cover());
        assertNull(Sandsight.survey(pos -> pos.getZ() >= 2 ? BLOCKED : OPEN, EYE, 0, 3, NORTH).cover());
    }

    @Test
    public void secondRankReversesWithWindAndRequiresVisibleStandableLee() {
        var survey = Sandsight.survey(wall(6), EYE, 0, 2, NORTH);
        assertEquals(Direction.NORTH, survey.downwind());
        assertEquals(new BlockPos(0, 65, 5), survey.lee());
        var reversed = Sandsight.survey(wall(6), EYE, 0, 2, NORTH.reverse());
        assertEquals(Direction.SOUTH, reversed.downwind());
        assertNull(reversed.lee());
        assertNull(Sandsight.survey(pos -> pos.getZ() == 6 ? SOLID : OPEN, EYE, 0, 2, NORTH).lee());
        assertNull(Sandsight.survey(pos -> pos.getZ() == 5 && pos.getY() == 64 ? BLOCKED : wall(6).at(pos), EYE, 0, 2, NORTH).lee());
        assertNull(Sandsight.survey(wall(6), EYE, 0, 3, Vec3.ZERO).downwind());
    }

    @Test
    public void surveyStopsAtUnknownTerrainAndHasFixedWorkPerViewer() {
        var reads = new AtomicInteger();
        var survey = Sandsight.survey(pos -> {
            reads.incrementAndGet();
            if (pos.getZ() > 5) fail("read beyond unloaded boundary");
            return pos.getZ() == 5 ? BLOCKED : OPEN;
        }, EYE, 0, 3, NORTH);
        assertNull(survey.cover());
        assertTrue(reads.get() < 120);
        reads.set(0);
        Sandsight.survey(pos -> { reads.incrementAndGet(); return OPEN; }, EYE, 45, 3, NORTH);
        assertTrue(reads.get() < 240);
    }

    @Test
    public void wakeMovesWithGuideAndRejectsUpwindOffAxisAndDistantTravelers() {
        var wake = Sandsight.windbreak(GUIDE, EYE, EAST, 20, AIR);
        assertEquals(VisibilityShape.Kind.WINDBREAK, wake.kind());
        assertTrue(Sandsight.inside(wake, EYE.add(16, 0, 0), AIR));
        assertTrue(Sandsight.inside(wake, EYE.add(7, 0, 3), AIR));
        assertFalse(Sandsight.inside(wake, EYE.add(16.1, 0, 0), AIR));
        assertFalse(Sandsight.inside(wake, EYE.add(7, 0, 3.1), AIR));
        assertFalse(Sandsight.inside(wake, EYE.add(-0.1, 0, 0), AIR));
        assertFalse(Sandsight.inside(wake, EYE.add(16, 0, 2), AIR));
        var moved = Sandsight.windbreak(GUIDE, EYE.add(9, 0, 0), EAST, 24, AIR);
        assertFalse(Sandsight.inside(moved, EYE.add(7, 0, 0), AIR));
        assertTrue(Sandsight.inside(moved, EYE.add(17, 0, 0), AIR));
    }

    @Test
    public void windbreakClipsAtWallAndChecksEachFollowersOwnSightLine() {
        var exact = Sandsight.windbreak(GUIDE, new Vec3(0.5, 65.62, 0), NORTH.reverse(), 100, wall(16));
        assertEquals(16, exact.end().z, 0.00001);
        var clipped = Sandsight.windbreak(GUIDE, EYE, NORTH.reverse(), 100, wall(5));
        assertEquals(5, clipped.end().z, 0.00001);
        assertFalse(Sandsight.inside(clipped, EYE.add(0, 0, 6), AIR));
        var wake = Sandsight.windbreak(GUIDE, EYE, EAST, 100, AIR);
        assertFalse(Sandsight.inside(wake, EYE.add(6, 0, 2), pos -> pos.getX() == 3 && pos.getZ() == 1 ? BLOCKED : OPEN));
    }

    @Test
    public void consentRequiresBothPartiesAndTeamAndCanBeWithdrawnByEitherSide() {
        var crew = new SandsightCrew();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        assertFalse(crew.follow(first, GUIDE, true));
        crew.lead(GUIDE);
        assertFalse(crew.follow(GUIDE, GUIDE, true));
        assertFalse(crew.follow(first, GUIDE, false));
        assertNull(crew.following(first));
        assertTrue(crew.follow(first, GUIDE, true));
        assertTrue(crew.follow(second, GUIDE, true));
        crew.stop(first);
        assertNull(crew.following(first));
        assertEquals(GUIDE, crew.following(second));
        crew.stop(GUIDE);
        assertNull(crew.following(second));
        crew.lead(GUIDE);
        assertNull(crew.following(second));
        crew.clear();
        assertFalse(crew.leading(GUIDE));
    }

    @Test
    public void privateFrameRoundTripExpiresOnTimeExitOrWorldChange() {
        var wake = Sandsight.windbreak(GUIDE, EYE, EAST, 20, AIR);
        var follower = new SandsightNetwork.Frame(MARS, wake.expires(), false, false, true, Sandsight.Survey.EMPTY, wake);
        var owner = new SandsightNetwork.Frame(ATUM, 28, true, true, false, Sandsight.survey(wall(4), EYE, 0, 2, NORTH), null);
        var off = new SandsightNetwork.Frame(ATUM, 28, false, false, false, Sandsight.Survey.EMPTY, null);
        for (var frame : List.of(owner, follower, off)) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                frame.write(buffer);
                assertEquals(frame, SandsightNetwork.Frame.read(buffer));
                assertEquals(0, buffer.readableBytes());
            } finally {
                buffer.release();
            }
        }
        assertTrue(follower.active(MARS, 27, EYE.add(6, 0, 0)));
        assertFalse(follower.active(MARS, 28, EYE));
        assertFalse(follower.active(MARS, 27, EYE.add(6, 0, 4)));
        assertFalse(follower.active(ATUM, 27, EYE));
        assertFalse(off.active(ATUM, 27, EYE));
        assertEquals(16, owner.nearPlane(3, 20, EYE), 0);
        assertEquals(2, owner.nearPlane(2, 20, EYE), 0);
        assertEquals(3, follower.nearPlane(3, 20, EYE), 0);
        assertEquals(3, off.nearPlane(3, 20, EYE), 0);
    }
}
