package art.arcane.auramprogression.mixin.adapt;

import art.arcane.adapt.client.hud.HudOptions;
import art.arcane.adapt.client.hud.HudWidget;
import art.arcane.adapt.client.hud.HudXpLine;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.auram.ui.adapt.AdaptDarkPalette;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "art.arcane.adapt.client.hud.SkillTrackerWidget", remap = false)
abstract class AdaptTrackerTintMixin {
    @WrapOperation(method = "drawLine", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/hud/SkillTrackerWidget;paper(D)I"))
    private int auram$tintXpRow(double highlight, Operation<Integer> original,
                                UiDraw draw, HudWidget.Frame frame, HudOptions.Skills options, HudXpLine line) {
        return auram$skillRow(highlight, frame, line.skillId());
    }

    @WrapOperation(method = "drawPinned", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/hud/SkillTrackerWidget;paper(D)I"))
    private int auram$tintPinnedRow(double highlight, Operation<Integer> original,
                                    UiDraw draw, HudWidget.Frame frame, HudOptions.Skills options, String skillId) {
        return auram$skillRow(highlight, frame, skillId);
    }

    private static int auram$skillRow(double highlight, HudWidget.Frame frame, String skillId) {
        var skill = frame.model().skill(skillId);
        int paper = AdaptDarkPalette.card(skill == null ? 0 : skill.color(), skill != null, highlight);
        return (paper & 0xffffff) | 0xf5000000;
    }
}
