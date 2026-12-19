package art.arcane.auramprogression.mixin.skillassign;

import art.arcane.auram.compat.dimensions.DimensionEffects;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Player.class)
abstract class DimensionExhaustionMixin {
    @ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
    private float auram$reduceExhaustion(float exhaustion) {
        return DimensionEffects.retainHunger((Player) (Object) this, exhaustion);
    }
}
