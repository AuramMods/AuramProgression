package art.arcane.auramprogression.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import art.arcane.auram.ui.compat.AdaptHookCheck;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;
import java.util.Set;

public final class ProgressionMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger("Auram");
    // Adapt hooks that only change how Adapt looks or when it applies edits. One that no longer matches Adapt is
    // left out with a warning; every other Adapt hook stays required.
    private static final Set<String> SOFT_ADAPT_HOOKS = Set.of(
            "art.arcane.auramprogression.mixin.adapt.AdaptHudPaintMixin",
            "art.arcane.auramprogression.mixin.adapt.AdaptTrackerTintMixin",
            "art.arcane.auramprogression.mixin.adapt.AdaptToastWidgetMixin");

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String optionalTarget = optionalTarget(mixinClassName);
        if (optionalTarget == null) return true;
        try {
            var provider = MixinService.getService().getBytecodeProvider();
            if (mixinClassName.equals("art.arcane.auramprogression.mixin.insight.JadeEntityTooltipMixin")) {
                provider.getClassNode("art.arcane.adapt.api.AdaptApi");
            }
            if ((mixinClassName.startsWith("art.arcane.auramprogression.mixin.felling.")
                    || mixinClassName.startsWith("art.arcane.auramprogression.mixin.questadapt."))
                    && !optionalTarget.equals(targetClassName)) {
                provider.getClassNode(targetClassName);
            }
            provider.getClassNode(optionalTarget);
            if (SOFT_ADAPT_HOOKS.contains(mixinClassName)) {
                String mismatch = AdaptHookCheck.mismatch(provider.getClassNode(mixinClassName),
                        provider.getClassNode(targetClassName), ProgressionMixinPlugin::classNode);
                if (mismatch != null) {
                    LOGGER.warn("Skipping {}: {}", mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1), mismatch);
                    return false;
                }
            }
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + optionalTarget, e);
        }
    }

    private static ClassNode classNode(String name) {
        try {
            return MixinService.getService().getBytecodeProvider().getClassNode(name);
        } catch (ClassNotFoundException | IOException e) {
            return null;
        }
    }

    private static String optionalTarget(String mixinClassName) {
        return switch (mixinClassName) {
            case "art.arcane.auramprogression.mixin.visibility.IrisVisibilityMixin" ->
                    "net.irisshaders.iris.uniforms.CommonUniforms";
            case "art.arcane.auramprogression.mixin.questadapt.QuestRewardClaimMixin" ->
                    "dev.ftb.mods.ftbquests.quest.TeamData";
            case "art.arcane.auramprogression.mixin.questadapt.QuestRewardOwnershipMixin" ->
                    "dev.ftb.mods.ftbquests.quest.reward.Reward";
            case "art.arcane.auramprogression.mixin.questadapt.DimensionChapterVisibilityMixin" ->
                    "dev.ftb.mods.ftbquests.quest.Chapter";
            case "art.arcane.auramprogression.mixin.felling.PlayerTreeCutMixin", "art.arcane.auramprogression.mixin.felling.TreeRemovalMixin" ->
                    "art.arcane.adapt.content.skill.SkillAxes";
            case "art.arcane.auramprogression.mixin.adapt.DiscoveryInsightMixin" ->
                    "art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight";
            case "art.arcane.auramprogression.mixin.adapt.InsightHudMixin" -> "art.arcane.adapt.client.insight.InsightHud";
            case "art.arcane.auramprogression.mixin.jade.JadeOverlayMixin" -> "snownee.jade.overlay.OverlayRenderer";
            case "art.arcane.auramprogression.mixin.insight.JadeEntityTooltipMixin" -> "snownee.jade.impl.EntityAccessorClientHandler";
            case "art.arcane.auramprogression.mixin.insight.NeatHealthBarMixin" -> "vazkii.neat.HealthBarRenderer";
            case "art.arcane.auramprogression.mixin.adapt.AdaptToastLookMixin" -> "art.arcane.adapt.client.hud.ToastLook";
            case "art.arcane.auramprogression.mixin.adapt.AdaptToastWidgetMixin" -> "art.arcane.adapt.client.hud.ToastWidget";
            case "art.arcane.auramprogression.mixin.adapt.AdaptTrackerTintMixin" -> "art.arcane.adapt.client.hud.SkillTrackerWidget";
            case "art.arcane.auramprogression.mixin.adapt.AdaptHudPaintMixin" -> "art.arcane.adapt.client.hud.HudPaint";
            default -> null;
        };
    }

    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String name, IMixinInfo info) { }
    @Override public void postApply(String target, ClassNode node, String name, IMixinInfo info) { }
}
