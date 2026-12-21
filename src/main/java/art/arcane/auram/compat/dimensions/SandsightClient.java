package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.AuramProgression;
import art.arcane.auramprogression.visibility.VisibilityClient;
import art.arcane.auramprogression.visibility.VisibilityShape;
import com.mojang.blaze3d.shaders.FogShape;
import net.irisshaders.iris.Iris;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

@Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID, value = Dist.CLIENT)
public final class SandsightClient {
    private static final String[] BEARINGS = {"E", "SE", "S", "SW", "W", "NW", "N", "NE"};
    private static final Method ATUM_FIELD = atumField();
    private static final List<Particle> EDGES = new ArrayList<>(8);
    private static SandsightNetwork.Frame frame;
    private static LocalPlayer viewer;
    private static int expires;
    private static boolean nativeFog;

    private SandsightClient() {}

    static void receive(SandsightNetwork.Frame next) {
        var client = Minecraft.getInstance();
        frame = next;
        viewer = client.player;
        expires = viewer == null ? 0 : viewer.tickCount + Sandsight.LIFETIME;
        if (!valid(client)) {
            clear();
            return;
        }
        nativeFog = next.nativeStorm() && !replacedFog();
        if (!nativeFog && !next.dust()) {
            clear();
            return;
        }
        VisibilityClient.sandSight(next.personal() ? Sandsight.RANGE : 0, next.wake());
        clearEdges();
        if (next.wake() != null && client.options.particles().get() != ParticleStatus.MINIMAL) markEdges(next.wake());
    }

    private static Method atumField() {
        if (!ModList.get().isLoaded("auramatmos") || !ModList.get().isLoaded("oculus")) return null;
        try {
            return Class.forName("art.arcane.auram.weather.client.WeatherClient", false, SandsightClient.class.getClassLoader())
                    .getMethod("hasAtumWeather");
        } catch (ReflectiveOperationException missing) {
            return null;
        }
    }

    private static boolean replacedFog() {
        if (ATUM_FIELD == null || !"AuramBliss".equals(Iris.getCurrentPackName())) return false;
        try {
            return Boolean.TRUE.equals(ATUM_FIELD.invoke(null));
        } catch (ReflectiveOperationException unavailable) {
            return true;
        }
    }

    private static boolean valid(Minecraft client) {
        return frame != null && viewer != null && viewer == client.player && client.getCameraEntity() == viewer
                && viewer.isAlive() && !viewer.isSpectator() && !viewer.isCreative() && viewer.tickCount < expires
                && frame.active(viewer.level().dimension().location(), viewer.level().getGameTime(), viewer.getEyePosition());
    }

    private static void clear() {
        clearEdges();
        frame = null;
        viewer = null;
        nativeFog = false;
        VisibilityClient.sandSight(0, null);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && frame != null && !valid(Minecraft.getInstance())) clear();
    }

    @SubscribeEvent(priority = EventPriority.LOW, receiveCanceled = true)
    public static void fog(ViewportEvent.RenderFog event) {
        if (!nativeFog || !event.isCanceled() || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN
                || event.getType() != FogType.NONE || event.getFogShape() != FogShape.SPHERE
                || !valid(Minecraft.getInstance()) || event.getCamera().getEntity() != viewer
                || viewer.hasEffect(MobEffects.BLINDNESS) || viewer.hasEffect(MobEffects.DARKNESS)) return;
        event.setNearPlaneDistance(frame.nearPlane(event.getNearPlaneDistance(), event.getFarPlaneDistance(), viewer.getEyePosition()));
    }

    private static void markEdges(VisibilityShape wake) {
        Vec3 axis = wake.end().subtract(wake.start());
        Vec3 side = axis.normalize().cross(new Vec3(0, 1, 0)).scale(wake.radius());
        for (int step = 1; step <= 4; step++) {
            Vec3 center = wake.start().add(axis.scale(step * 0.25)).add(0, -1, 0);
            edge(center.add(side));
            edge(center.subtract(side));
        }
    }

    private static void clearEdges() {
        EDGES.forEach(Particle::remove);
        EDGES.clear();
    }

    private static void edge(Vec3 point) {
        Particle particle = Minecraft.getInstance().particleEngine.createParticle(ParticleTypes.END_ROD,
                point.x, point.y, point.z, 0, 0.01, 0);
        if (particle == null) return;
        particle.setLifetime(Sandsight.LIFETIME);
        EDGES.add(particle);
    }

    @SubscribeEvent
    public static void directions(RenderGuiEvent.Post event) {
        var client = Minecraft.getInstance();
        if (client.options.hideGui || !valid(client) || client.screen != null) return;
        var survey = frame.survey();
        StringJoiner text = new StringJoiner("   ");
        if (survey.cover() != null) text.add("Cover " + bearing(survey.cover()));
        if (survey.downwind() != null) text.add("Wind to " + survey.downwind().getName());
        if (survey.lee() != null) text.add(survey.lee().equals(BlockPos.containing(viewer.getEyePosition()))
                ? "Sheltered" : "Shelter " + bearing(survey.lee()));
        if (text.length() == 0) return;
        var graphics = event.getGuiGraphics();
        graphics.drawCenteredString(client.font, text.toString(), graphics.guiWidth() / 2, graphics.guiHeight() / 2 + 24, 0xFFF0C3);
    }

    private static String bearing(BlockPos pos) {
        Vec3 offset = Vec3.atCenterOf(pos).subtract(viewer.getEyePosition());
        int octant = (int) Math.round(Math.atan2(offset.z, offset.x) * 4 / Math.PI) & 7;
        return Math.min(Sandsight.RANGE, Math.round(offset.length())) + "m " + BEARINGS[octant];
    }
}
