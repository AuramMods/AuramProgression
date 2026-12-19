package art.arcane.auram.compat.adapt;

import art.arcane.adapt.api.xp.XpCurve;
import art.arcane.adapt.api.xp.XpCurves;

/** Auram's stepped level curve: level L costs 775 + (L-1)^2.25 XP. Chosen with {@code addonXpCurve = "auram"}. */
public final class AuramXpCurve implements XpCurve {
    public static final String NAME = "auram";

    AuramXpCurve() {}

    static void install() {
        XpCurves.register(NAME, new AuramXpCurve());
    }

    @Override
    public double xpForLevel(double level) {
        double threshold = 0.0;
        for (int current = 1; current < level; current++) {
            threshold += cost(current);
        }
        return threshold;
    }

    @Override
    public double levelForXp(double xp, int maximumLevel) {
        if (!(xp > 0.0)) return 0.0;
        int cap = Math.max(1, maximumLevel);
        double threshold = 0.0;
        for (int current = 1; current < cap; current++) {
            threshold += cost(current);
            if (xp < threshold) return current;
        }
        return cap;
    }

    private static double cost(int level) {
        return 775.0 + Math.pow(level - 1.0, 2.25);
    }
}
