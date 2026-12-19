package art.arcane.auram.compat.adapt;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class AuramXpCurveTest {
    private final AuramXpCurve curve = new AuramXpCurve();

    @Test
    public void eachLevelStartsWhereTheCurveSaysItDoes() {
        for (int level = 1; level < 200; level++) {
            double start = curve.xpForLevel(level);
            assertEquals(level, curve.levelForXp(Math.max(start, 0.5), 1000), 0.0);
            assertEquals(level, curve.levelForXp(curve.xpForLevel(level + 1) - 0.5, 1000), 0.0);
        }
    }

    @Test
    public void levelsStopAtTheCap() {
        assertEquals(0.0, curve.levelForXp(0.0, 1000), 0.0);
        assertEquals(10.0, curve.levelForXp(1.0e12, 10), 0.0);
        assertEquals(775.0, curve.xpForLevel(2), 1.0e-9);
    }
}
