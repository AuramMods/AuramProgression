package art.arcane.auram.compat.adapt;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.AdaptAddon;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.auramprogression.api.Families;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.policy.AdaptPolicies;
import art.arcane.adapt.api.text.MessageBundle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.auram.compat.dimensions.DimensionAdaptations;
import art.arcane.auram.compat.quests.AdaptQuestProgress;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;

import java.util.UUID;

public final class AuramAdapt {
    private AuramAdapt() {}

    public static void install(boolean questsLoaded, Families.Selection families) {
        AdaptPolicies.suspension(ZeroAdapt::suspended);
        AuramSkills.installAccess();
        AuramXpCurve.install();
        AdaptApi.addons().install(new AdaptAddon() {
            @Override
            public String namespace() {
                return "auram";
            }

            @Override
            public void register(ContentRegistrar registrar) {
                registrar.messages(MessageBundle.builder()
                        .message("insight.description", "Rank I unlocks Jade and reveals health bars above visible creatures. "
                                + "Rank II adds armor. Rank III reveals the rest of the creature's details. "
                                + "Higher ranks extend inspection range. Rank V unlocks "
                                + "weather radar on the map and minimap.")
                        .message("overlay.jade", "Jade Tooltips")
                        .message("overlay.weather-radar", "Weather Radar")
                        .message("overlay.flux-radar", "Flux Radar")
                        .build());
                AuramSkills.registerContent(registrar);
                registrar.listener(new AdaptKnowledgeNetwork.Listener());
                DimensionAdaptations.register(registrar);
                GameplaySkillXp.register(registrar);
                if (questsLoaded) AdaptQuestProgress.register(registrar);
                for (var family : families.enabled()) family.content().accept(registrar);
                if (families.includesAssets()) registrar.assets(new FamilyAssets(families.all()));
            }
        });
    }

    public static PlayerProfile profile(ServerPlayer player) {
        return player instanceof FakePlayer ? null : profile(player.getUUID());
    }

    static PlayerProfile profile(PlayerRef player) {
        return player == null || player.isFakePlayer() ? null : profile(player.uuid());
    }

    private static PlayerProfile profile(UUID player) {
        if (!AdaptApi.isRunning() || AdaptApi.isStopping()) return null;
        return AdaptApi.players().find(player).filter(PlayerProfile::isReady).orElse(null);
    }
}
