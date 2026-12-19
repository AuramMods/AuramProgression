package art.arcane.auramprogression.mixin.adapt;

import art.arcane.adapt.client.hud.HudModel;
import art.arcane.adapt.client.hud.HudToast;
import art.arcane.adapt.client.hud.HudWidget;
import art.arcane.adapt.client.hud.HudWidgetConfig;
import art.arcane.adapt.client.theme.PageTheme;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.auram.ui.adapt.AdaptDarkPalette;
import art.arcane.auram.client.adapt.AdaptToastStyle;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "art.arcane.adapt.client.hud.ToastWidget", remap = false)
abstract class AdaptToastWidgetMixin {
    @Unique private HudModel auram$toastModel;

    @WrapMethod(method = "render")
    private void auram$passSkillCatalog(UiDraw draw, HudWidget.Frame frame, HudWidgetConfig config,
                                         HudWidget.Size size, Operation<Void> original) {
        HudModel previous = auram$toastModel;
        auram$toastModel = frame.model();
        try {
            original.call(draw, frame, config, size);
        } finally {
            auram$toastModel = previous;
        }
    }

    @Inject(method = "look", at = @At("RETURN"))
    private void auram$colorToast(UiDraw draw, HudToast toast, CallbackInfoReturnable<Object> cir,
                                  @Local PageTheme theme) {
        var style = (AdaptToastStyle) cir.getReturnValue();
        var skill = toast.skillId().isEmpty() || auram$toastModel == null
                ? null : auram$toastModel.skill(toast.skillId());
        int lead = skill != null ? skill.color() : theme != null ? theme.lead().color('p') : AdaptDarkPalette.ACCENT;
        int partner = theme != null && theme.mutated() ? theme.partner().color('p') : lead;
        if (theme != null && theme.mutated()) lead = theme.lead().color('p');
        style.auram$darkStyle(toast.kind(), skill != null || theme != null, lead, partner);
    }

    @ModifyConstant(method = "drawCard", constant = {@Constant(intValue = 0x46e2b648), @Constant(intValue = 0x38b070c8)})
    private static int auram$softenLevelFlash(int color) {
        return color & 0xffffff | 0x24000000;
    }

    @ModifyArg(method = "divider", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/hud/HudPaint;fade(ID)I"), index = 0)
    private static int auram$useDarkDivider(int color) {
        return (color & 0xff000000) | (AdaptDarkPalette.BORDER & 0xffffff);
    }
}
