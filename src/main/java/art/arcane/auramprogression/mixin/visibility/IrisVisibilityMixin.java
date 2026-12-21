package art.arcane.auramprogression.mixin.visibility;

import art.arcane.auramprogression.visibility.VisibilityUniforms;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = CommonUniforms.class, remap = false)
abstract class IrisVisibilityMixin {
    @Inject(method = "generalCommonUniforms", at = @At("TAIL"))
    private static void auram$visibility(UniformHolder uniforms, FrameUpdateNotifier notifier,
                                          PackDirectives directives, CallbackInfo callback) {
        VisibilityUniforms.register(uniforms);
    }
}
