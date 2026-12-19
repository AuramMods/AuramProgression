package art.arcane.auram.client.adapt;

import art.arcane.adapt.api.insight.InsightKind;
import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.auram.compat.adapt.InsightRanks;
import art.arcane.auram.compat.adapt.OverlayPreference;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;

import java.util.EnumSet;
import java.util.Set;

public final class InsightVisibility {
    private static final String DISCOVERY = "adapt:discovery";

    private static PlayerView lastPlayer;
    private static CatalogView lastCatalog;
    private static int lastRank;
    private static boolean lastFullDetails;
    private static Set<InsightKind> lastTargets = Set.of();
    private static Set<OverlayPreference> lastDisabledOverlays = Set.of();

    private InsightVisibility() {}

    public static boolean permits(int requiredRank) {
        var minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null) return false;

        boolean creative = minecraft.player.isCreative();
        int rank = !creative && ModList.get().isLoaded("adapt") ? rank() : 0;
        return permits(creative, rank, requiredRank);
    }

    static boolean permits(boolean creative, int rank, int requiredRank) {
        return creative || rank >= requiredRank;
    }

    public static boolean permits(OverlayPreference overlay) {
        return permits(overlay.requiredRank) && overlayEnabled(overlay);
    }

    public static boolean overlayEnabled(OverlayPreference overlay) {
        if (!ModList.get().isLoaded("adapt")) return true;
        rank();
        return !lastDisabledOverlays.contains(overlay);
    }

    public static int rank() {
        AdaptClient client = AdaptClient.instance();
        var state = client == null ? null : client.net().state();
        PlayerView player = state == null ? null : state.player();
        CatalogView catalog = state == null ? null : state.catalog();
        if (player != lastPlayer || catalog != lastCatalog) {
            lastPlayer = player;
            lastCatalog = catalog;
            lastRank = rank(player, catalog);
            lastTargets = targets(player);
            lastFullDetails = fullDetails(player);
            lastDisabledOverlays = disabledOverlays(player);
        }
        return lastRank;
    }

    public static Set<InsightKind> targets() {
        rank();
        return lastTargets;
    }

    public static boolean fullDetails() {
        rank();
        return lastFullDetails;
    }

    static Set<OverlayPreference> disabledOverlays(PlayerView player) {
        if (player == null) return Set.of();
        var disabled = EnumSet.noneOf(OverlayPreference.class);
        var controls = OverlayPreference.values();
        for (var preference : player.preferences()) {
            var key = preference.key();
            if (key.owner() != PreferenceOwner.ADAPTATION || !preference.value().equals("OFF")) continue;
            for (var control : controls) {
                if (control.matches(key.ownerId(), key.preferenceId())) disabled.add(control);
            }
        }
        return disabled;
    }

    private static boolean fullDetails(PlayerView player) {
        return player != null && player.preferences().stream().noneMatch(preference -> {
            var key = preference.key();
            return key.owner() == PreferenceOwner.ADAPTATION && key.ownerId().equals(InsightRanks.INSIGHT)
                    && key.preferenceId().equals("full-details") && preference.value().equals("OFF");
        });
    }

    static Set<InsightKind> targets(PlayerView player) {
        if (player == null) return Set.of();
        var targets = EnumSet.allOf(InsightKind.class);
        for (var preference : player.preferences()) {
            var key = preference.key();
            if (key.owner() != PreferenceOwner.ADAPTATION || !key.ownerId().equals(InsightRanks.INSIGHT)
                    || !preference.value().equals("OFF")) continue;
            switch (key.preferenceId()) {
                case "players" -> targets.remove(InsightKind.PLAYER);
                case "hostile" -> targets.remove(InsightKind.HOSTILE);
                case "passive" -> targets.remove(InsightKind.PASSIVE);
            }
        }
        return Set.copyOf(targets);
    }

    static int rank(PlayerView player, CatalogView catalog) {
        int rank = CatalogIndex.level(player, InsightRanks.INSIGHT);
        if (rank == 0 || catalog == null) return 0;

        for (var preference : player.preferences()) {
            var key = preference.key();
            if (key.preferenceId().equals("enabled") && preference.value().equals("OFF")
                    && (key.owner() == PreferenceOwner.ADAPTATION && key.ownerId().equals(InsightRanks.INSIGHT)
                    || key.owner() == PreferenceOwner.SKILL && key.ownerId().equals(DISCOVERY))) {
                return 0;
            }
        }

        return catalog.skills().stream()
                .filter(skill -> skill.id().equals(DISCOVERY) && skill.enabled())
                .flatMap(skill -> skill.adaptations().stream())
                .anyMatch(adaptation -> adaptation.id().equals(InsightRanks.INSIGHT) && adaptation.enabled()) ? rank : 0;
    }
}
