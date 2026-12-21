package art.arcane.auramprogression.mixin.skillassign;

import art.arcane.auram.compat.dimensions.DimensionPlatformClient;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class DimensionGloamMixin {
    @ModifyReturnValue(method = "shouldEntityAppearGlowing", at = @At("RETURN"))
    private boolean auram$gloam(boolean visible, Entity target) {
        return visible || DimensionPlatformClient.silhouette(target);
    }
}
