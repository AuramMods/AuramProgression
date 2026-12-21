package art.arcane.auramprogression.visibility;

import art.arcane.auramprogression.visibility.AdaptActionKey.Press;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class AdaptActionKeyTest {
    @Test
    public void onlyAltCyclesAndControlAlwaysTogglesHints() {
        assertEquals(Press.ACTIVATE, Press.resolve(false, false));
        assertEquals(Press.NEXT, Press.resolve(false, true));
        assertEquals(Press.TOGGLE_HINTS, Press.resolve(true, false));
        assertEquals(Press.TOGGLE_HINTS, Press.resolve(true, true));
    }
}
