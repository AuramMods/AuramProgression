package art.arcane.auramprogression.mixin.insight;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "vazkii.neat.HealthBarRenderer", remap = false)
abstract class NeatHealthBarMixin {
    @Inject(method = "hookRender", at = @At("HEAD"), cancellable = true)
    private static void auram$hideNeatHealthBars(CallbackInfo ci) {
        ci.cancel();
    }
}
