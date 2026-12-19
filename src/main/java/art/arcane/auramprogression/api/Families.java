package art.arcane.auramprogression.api;

import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

public final class Families {
    private static final Families REGISTRY = new Families();
    private final Map<String, Family> contributions = new HashMap<>();
    private volatile Map<String, Family> active;

    Families() {}

    public static void add(Family family) {
        REGISTRY.collect(family);
    }

    public static Selection activate(Predicate<String> loaded) {
        return REGISTRY.select(loaded);
    }

    public static void discover(String id, ServerPlayer player) {
        Family family = REGISTRY.lookup(id);
        if (family != null) family.discover().accept(player);
    }

    public static boolean has(String id, ServerPlayer player, String proof) {
        Family family = REGISTRY.lookup(id);
        return family != null && family.proof().test(player, proof);
    }

    synchronized void collect(Family family) {
        if (active != null) throw new IllegalStateException("Late family: " + family.id());
        if (contributions.putIfAbsent(family.id(), family) != null) {
            throw new IllegalArgumentException("Duplicate family: " + family.id());
        }
    }

    synchronized Selection select(Predicate<String> loaded) {
        if (active != null) throw new IllegalStateException("Already activated");
        List<Family> all = contributions.values().stream()
                .sorted(Comparator.comparingInt(Family::order).thenComparing(Family::id)).toList();
        List<Family> enabled = all.stream().filter(family -> family.requiredMods().stream().allMatch(loaded)).toList();
        Map<String, Family> byId = new HashMap<>();
        enabled.forEach(family -> byId.put(family.id(), family));
        active = Map.copyOf(byId);
        return new Selection(all, enabled);
    }

    Family lookup(String id) {
        var snapshot = active;
        return snapshot == null ? null : snapshot.get(id);
    }

    public record Selection(List<Family> all, List<Family> enabled) {
        public boolean includesAssets() {
            return enabled.stream().anyMatch(Family::enablesAssets);
        }
    }
}
