package art.arcane.auramprogression.api;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.Assert.*;

public class FamiliesTest {
    private Family family(String id, int order, boolean assets, List<String> events, String... mods) {
        return new Family("auram:" + id, order, List.of(mods), getClass(), assets,
                () -> events.add("install:" + id), registrar -> events.add("content:" + id),
                () -> events.add("quests:" + id), player -> events.add("discover:" + id),
                (player, proof) -> proof.equals(id));
    }

    @Test
    public void registrationIsIndependentOfConstructorOrder() {
        var registry = new Families();
        var events = new ArrayList<String>();
        IntStream.range(0, 32).parallel().forEach(index ->
                registry.collect(family("example" + index, 31 - index, true, events, "example")));
        var selected = registry.select(mod -> true);
        assertEquals(32, selected.enabled().size());
        assertEquals(selected.all(), selected.enabled());
        assertTrue(selected.includesAssets());
        selected.enabled().forEach(family -> family.install().run());
        selected.enabled().forEach(family -> family.content().accept(null));
        selected.enabled().forEach(family -> family.quests().run());
        for (int index = 0; index < 32; index++) {
            String id = "example" + (31 - index);
            assertEquals("install:" + id, events.get(index));
            assertEquals("content:" + id, events.get(index + 32));
            assertEquals("quests:" + id, events.get(index + 64));
        }
        assertEquals(96, events.size());
        assertThrows(IllegalStateException.class, () -> registry.select(mod -> true));
        assertThrows(IllegalStateException.class, () -> registry.collect(family("late", 32, true, events)));
    }

    @Test
    public void missingRequirementsAndDuplicateIdsCannotInstallHooks() {
        var registry = new Families();
        var events = new ArrayList<String>();
        var extra = family("example", 2, true, events, "primary", "support");
        registry.collect(extra);
        registry.collect(family("second", 2, false, events, "primary"));
        assertThrows(IllegalArgumentException.class, () -> registry.collect(extra));
        assertNull(registry.lookup("auram:second"));
        var result = registry.select(Set.of("primary")::contains);
        assertEquals(extra, result.all().get(0));
        assertEquals(1, result.enabled().size());
        assertFalse(result.includesAssets());
        assertNull(registry.lookup("auram:example"));
        var selected = registry.lookup("auram:second");
        selected.discover().accept(null);
        assertTrue(selected.proof().test(null, "second"));
        assertFalse(selected.proof().test(null, "example"));
        assertEquals(List.of("discover:second"), events);
    }
}
