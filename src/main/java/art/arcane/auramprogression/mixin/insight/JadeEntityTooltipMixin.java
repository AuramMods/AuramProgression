package art.arcane.auramprogression.mixin.insight;

import art.arcane.auram.client.adapt.InsightVisibility;
import art.arcane.auram.compat.adapt.InsightRanks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.Identifiers;
import snownee.jade.api.config.IPluginConfig;

@Pseudo
@Mixin(targets = "snownee.jade.impl.EntityAccessorClientHandler", remap = false)
abstract class JadeEntityTooltipMixin {
    @WrapOperation(
            method = "gatherComponents(Lsnownee/jade/api/EntityAccessor;Ljava/util/function/Function;)V",
            at = @At(value = "INVOKE", target = "Lsnownee/jade/api/IEntityComponentProvider;appendTooltip(Lsnownee/jade/api/ITooltip;Lsnownee/jade/api/EntityAccessor;Lsnownee/jade/api/config/IPluginConfig;)V"))
    private void auram$revealCreatureDetails(IEntityComponentProvider provider, ITooltip tooltip,
                                            EntityAccessor accessor, IPluginConfig config, Operation<Void> append) {
        var id = provider.getUid();
        if (Identifiers.MC_ENTITY_HEALTH.equals(id) || Identifiers.MC_HORSE_STATS.equals(id)) return;
        if (!(accessor.getEntity() instanceof LivingEntity) || InsightVisibility.permits(InsightRanks.DETAILS)) {
            append.call(provider, tooltip, accessor, config);
            return;
        }
        int rank = InsightVisibility.rank();
        if (Identifiers.CORE_OBJECT_NAME.equals(id) || Identifiers.CORE_MOD_NAME.equals(id)
                || Identifiers.CORE_REGISTRY_NAME.equals(id)
                || rank >= InsightRanks.ARMOR && Identifiers.MC_ENTITY_ARMOR.equals(id)) {
            append.call(provider, tooltip, accessor, config);
        }
    }
}
