package art.arcane.auram.compat.dimensions;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class SandsightCrew {
    private final Map<UUID, UUID> leaders = new HashMap<>();

    void lead(UUID player) {
        leaders.put(player, player);
    }

    boolean leading(UUID player) {
        return player.equals(leaders.get(player));
    }

    boolean follow(UUID player, UUID leader, boolean teammates) {
        if (!teammates || player.equals(leader) || !leading(leader)) return false;
        stop(player);
        leaders.put(player, leader);
        return true;
    }

    UUID following(UUID player) {
        UUID leader = leaders.get(player);
        return player.equals(leader) ? null : leader;
    }

    void stop(UUID player) {
        if (player.equals(leaders.remove(player))) leaders.values().removeIf(player::equals);
    }

    void clear() {
        leaders.clear();
    }
}
