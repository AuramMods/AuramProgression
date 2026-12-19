package art.arcane.auram.compat.adapt;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AdaptLegacyPlayerDataTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void movesProfilesOverStaleCopiesBeforeAdaptChoosesAStore() throws Exception {
        Path world = folder.getRoot().toPath();
        Path legacy = Files.createDirectories(world.resolve("data/adapt/players"));
        Path storage = world.resolve("adapt");
        Files.writeString(legacy.resolve("a.json"), "current");
        Files.createDirectories(storage.resolve("players"));
        Files.writeString(storage.resolve("players/a.json"), "stale");

        assertEquals(1, AdaptLegacyPlayerData.migrate(legacy, storage));
        assertEquals("current", Files.readString(storage.resolve("players/a.json")));
        assertFalse(Files.exists(legacy));
    }

    @Test
    public void leavesAWorldThatAlreadyChoseAStore() throws Exception {
        Path world = folder.getRoot().toPath();
        Path legacy = Files.createDirectories(world.resolve("data/adapt/players"));
        Path storage = Files.createDirectories(world.resolve("adapt"));
        Files.writeString(legacy.resolve("a.json"), "current");
        Files.writeString(storage.resolve("store"), "SQLITE");

        assertEquals(0, AdaptLegacyPlayerData.migrate(legacy, storage));
        assertTrue(Files.exists(legacy.resolve("a.json")));
    }

    @Test
    public void doesNothingWithoutLegacyData() throws Exception {
        Path world = folder.getRoot().toPath();
        assertEquals(0, AdaptLegacyPlayerData.migrate(world.resolve("data/adapt/players"), world.resolve("adapt")));
    }
}
