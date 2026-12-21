package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptationLearnEvent;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk;
import art.arcane.auram.compat.dimensions.DimensionDuneSurf.Slide;
import art.arcane.auram.compat.dimensions.DimensionScarabGuard.Parry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.*;
import static org.junit.Assert.*;

public class DimensionAridTest {
    private static final List<Perk> ARID = List.of(SANDSIGHT, DUNE_SURF, SCARAB_GUARD);
    private static final UUID ATTACKER = UUID.randomUUID();
    private static final Vec3 RIDGE = new Vec3(0.5, 68, 0.5);

    @Test
    public void purchasesKeepOriginalKeysAndRequireThePlayersOwnProofAndArrival() {
        assertEquals(List.of("auram:arid/caravan_rations", "auram:arid/sun_tempered", "auram:arid/pharaohs_guard"),
                ARID.stream().map(perk -> perk.id.toString()).toList());
        assertEquals(List.of("auram:dimensions/arid/oasis", "auram:dimensions/arid/bandits", "auram:dimensions/arid/pharaoh"),
                ARID.stream().map(perk -> perk.proof.toString()).toList());
        for (var perk : ARID) {
            assertSame(DimensionSkill.ARID, perk.realm);
            assertFalse(perk.qualified(false, proof -> { throw new AssertionError(); }));
            assertFalse(perk.qualified(true, proof -> false));
            for (var earned : ARID) assertEquals(perk == earned, perk.qualified(true, earned.proof::equals));
        }
    }

    @Test
    public void actualLearnEventRejectsUnverifiedReferencesEvenForGrants() {
        var foreign = (PlayerRef) Proxy.newProxyInstance(PlayerRef.class.getClassLoader(), new Class<?>[]{PlayerRef.class},
                (proxy, method, args) -> { throw new AssertionError(method); });
        var unlocks = new DimensionAdaptations.Unlocks(Map.of(SANDSIGHT.id, SANDSIGHT,
                DUNE_SURF.id, DUNE_SURF, SCARAB_GUARD.id, SCARAB_GUARD));
        for (var perk : ARID) {
            for (boolean forced : List.of(false, true)) {
                var event = new AdaptationLearnEvent(foreign, perk.id, perk.realm.adaptId, 0, 1, 3L, forced);
                unlocks.onLearn(event);
                assertTrue(event.isCancelled());
            }
        }
    }

    @Test
    public void rankTextNamesOnlyAvailableActionsAndCosts() {
        for (int rank = 1; rank <= 3; rank++) {
            var surf = new StatLines();
            DimensionDuneSurf.addStats(rank, surf);
            String slide = String.join(" ", surf.lines());
            assertTrue(slide.contains("bandit") && slide.contains("downhill") && slide.contains("hold Adapt action"));
            assertTrue(slide.contains("Release") && slide.contains("No cooldown") && slide.contains("Turn off"));
            assertEquals(rank >= 2, slide.contains("gust"));
            assertEquals(rank == 3, slide.contains("dust"));
            var guard = new StatLines();
            DimensionScarabGuard.addStats(rank, guard);
            String shield = String.join(" ", guard.lines());
            assertTrue(shield.contains("Pharaoh") && shield.contains("5 to 10 ticks") && shield.contains("blind"));
            assertTrue(shield.contains("8-second cooldown") && shield.contains("Normal shield wear") && shield.contains("Turn off"));
            assertEquals(rank >= 2, shield.contains("double"));
            assertEquals(rank == 3, shield.contains("scarabs") && shield.contains("6 damage"));
            assertFalse((slide + shield).contains("%"));
        }
    }

    @Test
    public void downhillAcceleratesAndFlatSandPreservesMomentum() {
        var start = Slide.start(RIDGE, 0.1, 0);
        assertEquals(0.52, start.speed(), 0.0001);
        var downhill = start.advance(RIDGE.add(1, -1, 0), 1, 3);
        assertEquals(0.6, downhill.speed(), 0.0001);
        assertFalse(downhill.charged());
        assertNull(downhill.advance(RIDGE, 1, 5));
        var dropping = downhill.motion(new Vec3(1, 0, 0), -1, false);
        assertEquals(downhill.speed(), dropping.horizontalDistance(), 0.0001);
        assertTrue(dropping.y < -1);
        assertEquals(downhill.speed(), downhill.advance(RIDGE.add(2, -1, 0), 1, 4).speed(), 0);
        assertEquals(0.8, Slide.start(RIDGE, 0.79, 0).advance(RIDGE.add(1, -1, 0), 3, 2).speed(), 0);
    }

    @Test
    public void gustRequiresDescentAndIsSpentOncePerRise() {
        var start = Slide.start(RIDGE, 0, 0);
        assertFalse(start.charged());
        var descent = start.advance(RIDGE.add(1, -1, 0), 2, 3);
        var flat = descent.advance(RIDGE.add(2, -1, 0), 2, 4);
        assertTrue(flat.charged());
        var up = flat.advance(RIDGE.add(3, 0, 0), 2, 6);
        assertFalse(up.charged());
        assertNull(up.advance(RIDGE.add(4, 1, 0), 2, 7));
        assertEquals(flat.speed(), up.speed(), 0);
        assertFalse(descent.advance(RIDGE.add(2, -1, 0), 1, 4).charged());
        assertNull(flat.advance(RIDGE, 0, 5));
        assertNull(flat.advance(RIDGE, 3, 15));
        assertNull(flat.advance(RIDGE.add(9, -1, 0), 3, 5));
        assertNull(flat.advance(RIDGE.add(2, 1, 0), 3, 5));
    }

    @Test
    public void dustBreaksOnlyIntersectingPursuitUntilVentedExpiredOrDisabled() {
        var sight = new DimensionSight();
        Vec3 behind = RIDGE.add(-5, 0, 0);
        Vec3 rider = RIDGE.add(4, 0, 0);
        assertFalse(sight.obscures(ATTACKER, behind, rider, 0, point -> false));
        sight.dust(RIDGE, 5);
        assertTrue(sight.obscures(ATTACKER, behind, rider, 24, point -> false));
        assertFalse(sight.obscures(ATTACKER, behind, rider, 24, RIDGE::equals));
        assertFalse(sight.obscures(ATTACKER, rider.add(3, 0, 0), rider, 24, point -> false));
        assertFalse(sight.obscures(ATTACKER, behind.add(0, 0, 5), rider, 24, point -> false));
        assertFalse(sight.obscures(ATTACKER, behind, rider, 25, point -> false));
        sight.dust(RIDGE, 26);
        sight.expire(27, false, true);
        assertFalse(sight.obscures(ATTACKER, behind, rider, 27, point -> false));
    }

    @Test
    public void parryWindowRequiresRealBlockedDamageAndBlindsOnlyTheAttacker() {
        assertNull(Parry.block(0, ATTACKER, 6, 1, 0));
        assertNull(Parry.block(1, ATTACKER, 4, 1, 0));
        assertNull(Parry.block(1, ATTACKER, 11, 1, 0));
        assertNull(Parry.block(1, ATTACKER, 6, 0, 0));
        assertNotNull(Parry.block(1, ATTACKER, 10, 1, 0));
        assertFalse(Parry.block(1, ATTACKER, 5, 1, 0).draws(ATTACKER, 1, 3));
        var sight = new DimensionSight();
        sight.blind(ATTACKER, 7);
        assertTrue(sight.obscures(ATTACKER, Vec3.ZERO, RIDGE, 46, point -> true));
        assertFalse(sight.obscures(UUID.randomUUID(), Vec3.ZERO, RIDGE, 46, point -> false));
        assertFalse(sight.obscures(ATTACKER, Vec3.ZERO, RIDGE, 47, point -> false));
        sight.blind(ATTACKER, 48);
        sight.expire(49, true, false);
        assertFalse(sight.obscures(ATTACKER, Vec3.ZERO, RIDGE, 49, point -> false));
    }

    @Test
    public void doubleBindsOriginalTargetAndCannotUpgradeAfterTheBlock() {
        var decoy = Parry.block(2, ATTACKER, 8, 5, 10);
        assertTrue(decoy.draws(ATTACKER, 89, 2));
        assertFalse(decoy.draws(UUID.randomUUID(), 89, 2));
        assertFalse(decoy.draws(ATTACKER, 90, 2));
        assertFalse(decoy.draws(ATTACKER, 11, 1));
        assertFalse(decoy.releases(11, 3));
        var swarm = Parry.block(3, ATTACKER, 8, 5, 10);
        assertTrue(swarm.releases(89, 3));
        assertFalse(swarm.releases(90, 3));
        assertFalse(swarm.releases(11, 2));
        assertFalse(swarm.releases(11, 0));
    }

    @Test
    public void scarabsDetourWithoutCrossingSolidOrUnavailableCells() {
        var start = new BlockPos(0, 65, 0);
        var end = start.east(4);
        Predicate<BlockPos> open = pos -> pos.getY() == 65 && (pos.getX() != 2 || Math.abs(pos.getZ()) > 1);
        var route = DimensionScarabSwarm.route(start, end, open);
        assertEquals(8, route.size());
        var previous = start;
        for (var next : route) {
            assertEquals(1, previous.distManhattan(next));
            assertTrue(open.test(next));
            previous = next;
        }
        assertEquals(end, previous);
        var probes = new AtomicInteger();
        assertTrue(DimensionScarabSwarm.route(start, end, pos -> {
            probes.incrementAndGet();
            return pos.getX() < 2;
        }).isEmpty());
        assertTrue(probes.get() > 0 && probes.get() <= 128 * 6);
    }
}
