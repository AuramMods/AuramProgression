package art.arcane.auramprogression.mixin.skillassign;

import art.arcane.auram.compat.dimensions.DimensionSonic;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class DimensionSonicMixin {
    @Inject(method = "push(DDD)V", at = @At("HEAD"), cancellable = true)
    private void auram$splitBoom(double east, double up, double south, CallbackInfo callback) {
        if (DimensionSonic.absorb((Entity) (Object) this, east, up, south)) callback.cancel();
    }
}
