package art.arcane.auramprogression;

import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

import static org.junit.Assert.*;

public class RescueWindowTest {
    @Test
    public void recursiveAndReloadedSavesCannotSpendTwice() {
        var victim = new CompoundTag();
        assertTrue(RescueWindow.attempt(victim, 50, () -> {
            assertFalse(RescueWindow.attempt(victim, 50, () -> { throw new AssertionError(); }));
            return true;
        }));
        var reloaded = victim.copy();
        assertFalse(RescueWindow.attempt(reloaded, 649, () -> { throw new AssertionError(); }));
        assertTrue(RescueWindow.attempt(new CompoundTag(), 50, () -> true));
        assertTrue(RescueWindow.attempt(reloaded, 650, () -> true));
    }

    @Test
    public void failedRescueLetsTheNextProviderTry() {
        var victim = new CompoundTag();
        assertFalse(RescueWindow.attempt(victim, 5, () -> false));
        assertThrows(IllegalStateException.class, () -> RescueWindow.attempt(victim, 5,
                () -> { throw new IllegalStateException(); }));
        assertTrue(RescueWindow.attempt(victim, 5, () -> true));
    }
}
