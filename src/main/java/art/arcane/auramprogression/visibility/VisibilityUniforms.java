package art.arcane.auramprogression.visibility;

import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.minecraft.client.Minecraft;
import org.joml.Vector4f;

import static net.irisshaders.iris.gl.uniform.UniformUpdateFrequency.PER_FRAME;

public final class VisibilityUniforms {
    private VisibilityUniforms() {}

    public static void register(UniformHolder uniforms) {
        uniforms.uniform1i(PER_FRAME, "auramCutCount", () -> VisibilityClient.cuts().size());
        for (int index = 0; index < VisibilityShape.MAX_CUTS; index++) {
            int slot = index;
            uniforms.uniform4f(PER_FRAME, "auramCutStart[" + slot + "]", () -> point(cut(slot), true));
            uniforms.uniform4f(PER_FRAME, "auramCutEnd[" + slot + "]", () -> point(cut(slot), false));
        }
        uniforms.uniform1f(PER_FRAME, "auramSandSight", () -> (float) VisibilityClient.sight());
        uniforms.uniform4f(PER_FRAME, "auramWakeStart", () -> point(VisibilityClient.wake(), true));
        uniforms.uniform4f(PER_FRAME, "auramWakeEnd", () -> point(VisibilityClient.wake(), false));
    }

    private static VisibilityShape cut(int slot) {
        var cuts = VisibilityClient.cuts();
        return slot < cuts.size() ? cuts.get(slot) : null;
    }

    private static Vector4f point(VisibilityShape shape, boolean start) {
        if (shape == null) return new Vector4f();
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var relative = (start ? shape.start() : shape.end()).subtract(camera);
        float width = start ? shape.startRadius() : shape.radius();
        if (start && shape.lane()) width = -width;
        return new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, width);
    }
}
