package art.arcane.auram.compat.adapt;

import art.arcane.adapt.api.preference.CommonPreferences.Toggle;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

public enum OverlayPreference {
    JADE(InsightRanks.INSIGHT, "jade", InsightRanks.JADE),
    WEATHER_RADAR(InsightRanks.INSIGHT, "weather-radar", InsightRanks.WEATHER_RADAR),
    FLUX_RADAR("auram:thaumaturge/thaumic_sense", "flux-radar", 2);

    public final String adaptationId;
    public final String id;
    public final int requiredRank;

    OverlayPreference(String adaptationId, String id, int requiredRank) {
        this.adaptationId = adaptationId;
        this.id = id;
        this.requiredRank = requiredRank;
    }

    public boolean matches(String ownerId, String preferenceId) {
        return adaptationId.equals(ownerId) && id.equals(preferenceId);
    }

    public PlayerPreference<Toggle> define() {
        return PlayerPreference.of(id, Toggle.class, Toggle.ON, List.of(
                new PlayerPreference.Choice<>(Toggle.ON, Id.minecraft("lime_dye"), requiredRank),
                new PlayerPreference.Choice<>(Toggle.OFF, Id.minecraft("gray_dye"), requiredRank)))
                .labelled(Text.key("auram.overlay." + id));
    }
}
