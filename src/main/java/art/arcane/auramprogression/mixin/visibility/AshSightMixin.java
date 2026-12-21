package art.arcane.auramprogression.mixin.visibility;

import art.arcane.auramprogression.visibility.VisibilityFields;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class AshSightMixin {
    @ModifyReturnValue(method = "hasLineOfSight", at = @At("RETURN"))
    private boolean auram$ashSight(boolean visible, Entity target) {
        return visible && !VisibilityFields.blocked((LivingEntity) (Object) this, target);
    }
}
