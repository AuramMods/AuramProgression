package art.arcane.auramprogression.mixin.adapt;

import art.arcane.adapt.client.hud.HudPaint;
import art.arcane.auram.ui.adapt.AdaptDarkPalette;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = HudPaint.class, remap = false)
abstract class AdaptHudPaintMixin {
    @Inject(method = "inked", at = @At("HEAD"), cancellable = true)
    private static void auram$brightSkillInk(int color, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(AdaptDarkPalette.accent(color));
    }

    @ModifyExpressionValue(method = "paper(Lart/arcane/adapt/client/ui/UiDraw;IIIIID)V", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/hud/HudPaint;paperEdge()I"))
    private static int auram$slipEdge(int color) {
        return AdaptDarkPalette.BORDER;
    }

    @ModifyExpressionValue(method = "inkBar", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/hud/HudPaint;inkTrack()I"))
    private static int auram$slipTrack(int color) {
        return AdaptDarkPalette.TRACK;
    }
}
