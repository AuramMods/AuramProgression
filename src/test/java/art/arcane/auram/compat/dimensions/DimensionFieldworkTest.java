package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptationLearnEvent;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static art.arcane.auram.compat.dimensions.DimensionEarthling.*;
import static art.arcane.auram.compat.dimensions.DimensionHellscape.*;
import static org.junit.Assert.*;

public class DimensionFieldworkTest {
    @Test
    public void stableIdsAndProofsMatchTheOriginalRows() {
        String[] expected = {
                "heavenly cloudstep:skyroot crosswind:slider sky_vanguard:valkyrie_queen",
                "arid caravan_rations:oasis sun_tempered:bandits pharaohs_guard:pharaoh",
                "alien pearl_skin:enderman still_air:shulker void_anchor:dragon",
                "umbral gloam_sight:caverns night_skin:rockshroom shadow_feed:hunter",
                "hellscape cinder_stomach:blaze ashen_edge:wither_skeleton withering_resolve:ancient_debris",
                "soul quiet_soles:echoing_forest sonic_ward:temple soul_insulation:reinforced_echo",
                "earthling trail_rations:village deep_delver:diamonds blast_cover:creeper",
                "nightowl dusk_hunter:naga winter_hide:alpha_yeti twilight_recovery:lich"
        };
        var rows = Arrays.stream(Perk.values()).collect(Collectors.toMap(perk -> perk.id.toString(), perk -> perk));
        for (String line : expected) {
            var parts = line.split(" ");
            for (String pair : List.of(parts).subList(1, 4)) {
                var ids = pair.split(":");
                var perk = rows.remove("auram:" + parts[0] + "/" + ids[0]);
                assertNotNull(pair, perk);
                assertEquals("auram:dimensions/" + parts[0] + "/" + ids[1], perk.proof.toString());
                assertFalse(perk.qualified(false, proof -> true));
                for (var earned : Perk.values()) assertEquals(earned == perk, perk.qualified(true, earned.proof::equals));
            }
        }
        assertTrue(rows.isEmpty());
    }

    @Test
    public void rejectsUnverifiedLearnEventsAndHidesUnlearnedActions() {
        assertEquals(CommonPreferences.Toggle.OFF, DimensionAdaptations.MARKS.parse("OFF").orElseThrow());
        var foreign = (PlayerRef) Proxy.newProxyInstance(PlayerRef.class.getClassLoader(), new Class<?>[]{PlayerRef.class},
                (proxy, method, args) -> { throw new AssertionError(method); });
        var unlocks = new DimensionAdaptations.Unlocks(Arrays.stream(Perk.values()).collect(Collectors.toMap(perk -> perk.id, perk -> perk)));
        for (var perk : Perk.values()) {
            for (boolean forced : List.of(false, true)) {
                var event = new AdaptationLearnEvent(foreign, perk.id, perk.realm.adaptId, 0, 1, 3, forced);
                unlocks.onLearn(event);
                assertTrue(event.isCancelled());
            }
            if (perk.realm == DimensionSkill.ARID) continue;
            for (int rank = 1; rank <= 3; rank++) {
                var stats = new StatLines();
                perk.stats(rank, stats);
                assertTrue(stats.lines().contains("I: " + perk.stat));
                assertEquals(rank >= 2, stats.lines().contains("II: " + perk.details.get(0)));
                assertEquals(rank == 3, stats.lines().contains("III: " + perk.details.get(1)));
                assertTrue(stats.lines().contains("Unlock: " + perk.description));
            }
        }
    }

    @Test
    public void soundingStopsAtFirstPocketOrUnloadedBoundary() {
        var start = new BlockPos(5, 64, 8);
        for (var type : List.of(Space.WATER, Space.LAVA, Space.CAVE)) {
            var found = probe(start, pos -> pos.getY() == 48 ? type : Space.SOLID);
            assertEquals(new Opening(start.below(16), type), found);
        }
        assertNull(probe(start, pos -> pos.getY() == 47 ? Space.CAVE : Space.SOLID));
        assertNull(probe(start, pos -> pos.getY() == 63 ? Space.UNKNOWN : Space.CAVE));
    }

    @Test
    public void directionalBlastProtectionNeverGuardsTheFrontOrAnEmptyCamp() {
        var center = new BlockPos(5, 60, 9);
        var ahead = center.east(3).getCenter();
        for (int rank : List.of(1, 2)) {
            var brace = new Brace(center, new Vec3(1, 0, 0), rank, 100);
            assertTrue(brace.protects(ahead, center.west(5), false));
            assertFalse(brace.protects(ahead, center.east(), false));
            assertFalse(brace.protects(ahead, center.north(3), false));
            assertFalse(brace.protects(center.west().getCenter(), center, true));
        }
        var room = new Brace(center, Vec3.ZERO, 3, 100);
        assertTrue(room.protects(ahead, center.offset(-3, 3, 3), true));
        assertFalse(room.protects(ahead, center, false));
        assertFalse(room.protects(ahead, center.above(4), true));
    }

    @Test
    public void absorptionRequiresFullCostAndHeatNeedsAnIdleFurnaceWithSpace() {
        assertEquals(0.5F, saturationAfter(1.5F, false, 0), 0);
        assertEquals(0.9F, saturationAfter(0.9F, false, 0), 0);
        assertEquals(3, saturationAfter(3, true, 0), 0);
        assertEquals(3, saturationAfter(3, false, 1), 0);
        assertTrue(acceptsHeat(0, 1, 63, 64, true));
        assertFalse(acceptsHeat(1, 1, 0, 64, true));
        assertFalse(acceptsHeat(0, 2, 63, 64, true));
        assertFalse(acceptsHeat(0, 1, 0, 64, false));
        var axis = new Vec3(8, 0, 0);
        assertTrue(inCone(new Vec3(4, 1.5, 0), axis));
        assertFalse(inCone(new Vec3(4, 1.6, 0), axis));
        assertFalse(inCone(new Vec3(9, 0, 0), axis));
        assertFalse(inCone(new Vec3(-1, 0, 0), axis));
    }
}
