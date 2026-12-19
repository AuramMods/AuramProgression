package art.arcane.auramprogression.mixin.adapt;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.insight.InsightMark;
import art.arcane.adapt.api.insight.InsightView;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
import art.arcane.adapt.content.adaptation.discovery.InsightTier;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.entity.ModPlayerRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.auram.compat.adapt.InsightFocusNetwork;
import art.arcane.auram.compat.adapt.InsightRanks;
import art.arcane.auram.compat.adapt.OverlayPreference;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Mixin(value = DiscoveryInsight.class, remap = false)
abstract class DiscoveryInsightMixin {
    @Unique private static final PlayerPreference<?> AURAM_JADE = OverlayPreference.JADE.define();
    @Unique private static final PlayerPreference<?> AURAM_WEATHER_RADAR = OverlayPreference.WEATHER_RADAR.define();

    @ModifyReturnValue(method = "getPlayerPreferences", at = @At("RETURN"))
    private List<PlayerPreference<?>> auram$addOverlayControls(List<PlayerPreference<?>> preferences) {
        var controls = new ArrayList<>(preferences);
        controls.add(AURAM_JADE);
        controls.add(AURAM_WEATHER_RADAR);
        return List.copyOf(controls);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void auram$describeInsightRanks(CallbackInfo ci) {
        ((DiscoveryInsight) (Object) this).setDescriptionText(Text.key("auram.insight.description"));
    }

    @WrapOperation(method = "updateHudOwned", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/content/adaptation/discovery/InsightLens;lookTarget(Lart/arcane/adapt/platform/entity/PlayerRef;Lart/arcane/adapt/platform/value/Loc;D)Lart/arcane/adapt/platform/entity/LivingRef;"))
    private LivingRef auram$useClientFocus(PlayerRef player, Loc eye, double range, Operation<LivingRef> original) {
        if (!auram$usesClientFocus(player)) return original.call(player, eye, range);
        LivingEntity target = InsightFocusNetwork.selectedTarget(((ModPlayerRef) player).handle(), range);
        return target == null ? null : ModRefs.living(target);
    }

    @WrapOperation(method = "updateHudOwned", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/content/adaptation/discovery/DiscoveryInsight;nearbyMarks(Lart/arcane/adapt/platform/entity/PlayerRef;Lart/arcane/adapt/platform/entity/LivingRef;D)Ljava/util/List;"))
    private List<InsightMark> auram$useClientMarks(DiscoveryInsight insight, PlayerRef player, LivingRef target,
                                                   double range, Operation<List<InsightMark>> original) {
        return auram$usesClientFocus(player) ? List.of() : original.call(insight, player, target, range);
    }

    @WrapOperation(method = "acceptInspectionOwned", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/api/content/Cooldowns;isReady(Ljava/util/UUID;J)Z"))
    private boolean auram$validateInspectionReward(Cooldowns cooldowns, UUID id, long interval,
                                                    Operation<Boolean> original, @Local(argsOnly = true) PlayerRef owner,
                                                    @Local(ordinal = 1) UUID targetId) {
        if (!original.call(cooldowns, id, interval)) return false;
        if (!auram$usesClientFocus(owner)) return true;
        // Retain the server's visibility requirement for XP, only at the existing reward cooldown.
        var viewer = ((ModPlayerRef) owner).handle();
        var target = viewer.serverLevel().getEntity(targetId);
        return target != null && viewer.hasLineOfSight(target);
    }

    @Unique
    private static boolean auram$usesClientFocus(PlayerRef player) {
        return player instanceof ModPlayerRef ref && ref.handle().connection != null
                && InsightFocusNetwork.supported(ref.handle().connection.connection);
    }

    @WrapOperation(method = "updateHudOwned", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/content/adaptation/discovery/InsightTier;of(DZ)Lart/arcane/adapt/content/adaptation/discovery/InsightTier;"))
    private InsightTier auram$unlockAllCreatureStats(double levelPercent, boolean fullDetails,
                                                    Operation<InsightTier> original, @Local(ordinal = 0) int rank) {
        InsightTier tier = original.call(levelPercent, fullDetails);
        if (!fullDetails || rank < InsightRanks.DETAILS || tier.defenses()) return tier;
        return new InsightTier(true, true, true, tier.marks());
    }

    @WrapOperation(method = "acceptInspectionOwned", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/content/adaptation/discovery/DiscoveryInsight$Inspection;view()Lart/arcane/adapt/api/insight/InsightView;"))
    private InsightView auram$limitInspection(@Coerce Object inspection, Operation<InsightView> original,
                                             @Local(argsOnly = true) PlayerRef owner) {
        InsightView view = original.call(inspection);
        int rank = ((DiscoveryInsight) (Object) this).getActiveLevel(owner);
        if (rank >= InsightRanks.DETAILS) return view;
        return InsightView.builder(view.entityId(), view.typeId(), view.kind())
                .name(view.name())
                .health(view.health(), view.maxHealth())
                .absorption(view.absorption())
                .armor(rank >= InsightRanks.ARMOR ? view.armor() : 0D)
                .build();
    }
}
