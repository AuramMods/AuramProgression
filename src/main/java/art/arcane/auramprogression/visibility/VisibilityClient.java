package art.arcane.auramprogression.visibility;

import art.arcane.auramprogression.AuramProgression;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static art.arcane.auramprogression.visibility.VisibilityShape.Kind;

@Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID, value = Dist.CLIENT)
public final class VisibilityClient {
    private record Cloud(UUID owner, Vec3 center, float radius) {
        Cloud(VisibilityShape shape) {
            this(shape.owner(), shape.start(), shape.radius());
        }
    }

    private record Puff(Vec3 point, Particle particle) {}

    private static final int REFRESH_TICKS = 4;
    private static final int VENT_RENEWAL_GRACE = 2;
    private static final Map<Cloud, Puff[]> clouds = new HashMap<>();
    private static final List<Particle> edges = new ArrayList<>();
    private static int phase;
    private static boolean changed;
    private static List<VisibilityShape> fields = List.of();
    private static List<VisibilityShape> cuts = List.of();
    private static long serverTime;
    private static double sight;
    private static VisibilityShape wake;

    private VisibilityClient() {}

    public static void sandSight(double blocks, VisibilityShape windbreak) {
        sight = blocks;
        wake = windbreak;
    }

    public static List<VisibilityShape> fields() {
        return fields;
    }

    static double sight() {
        return sight;
    }

    static VisibilityShape wake() {
        return wake;
    }

    static List<VisibilityShape> cuts() {
        return cuts;
    }

    static void receive(VisibilityNetwork.Frame frame) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(frame.dimension())) return;
        serverTime = frame.time();
        replace(frame.fields());
    }

    private static void replace(List<VisibilityShape> next) {
        fields = List.copyOf(next);
        cuts = fields.stream().filter(shape -> shape.kind() != Kind.ASH).toList();
        var active = fields.stream().filter(shape -> shape.kind() == Kind.ASH).map(Cloud::new).toList();
        clouds.entrySet().removeIf(entry -> {
            if (active.contains(entry.getKey())) return false;
            discard(entry.getValue());
            return true;
        });
        changed = true;
        if (cuts.isEmpty()) clearEdges();
    }

    private static void discard(Puff[] puffs) {
        for (var puff : puffs) {
            if (puff != null) puff.particle().remove();
        }
    }

    private static void clearEdges() {
        edges.forEach(Particle::remove);
        edges.clear();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            AdaptActionKey.reset();
            replace(List.of());
            sandSight(0, null);
        }
    }

    static boolean timedOut(VisibilityShape field, long estimatedTime) {
        int grace = field.kind() == Kind.VENT && field.rank() == 3 ? VENT_RENEWAL_GRACE : 0;
        return estimatedTime - field.expires() >= grace;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || fields.isEmpty()) return;
        var client = Minecraft.getInstance();
        if (client.isPaused() || client.level == null || client.player == null) return;
        if (fields.stream().anyMatch(field -> timedOut(field, serverTime))) {
            replace(fields.stream().filter(field -> !timedOut(field, serverTime)).toList());
        }
        boolean refreshEdges = changed || phase == 0;
        if (refreshEdges) clearEdges();
        for (var shape : fields) {
            if (shape.kind() == Kind.ASH) cloud(client, shape);
            else if (refreshEdges && (shape.kind() == Kind.VENT || shape.lane())) rim(client, shape);
        }
        changed = false;
        phase = (phase + 1) % REFRESH_TICKS;
        serverTime++;
    }

    private static void cloud(Minecraft client, VisibilityShape shape) {
        var level = client.level;
        var viewer = client.player;
        double radius = shape.radius();
        Vec3 center = shape.start();
        boolean own = shape.owner().equals(viewer.getUUID());
        int count = switch (client.options.particles().get()) {
            case ALL -> 180;
            case DECREASED -> 64;
            case MINIMAL -> 16;
        };
        var key = new Cloud(shape);
        var puffs = clouds.get(key);
        boolean fresh = puffs == null || puffs.length != count;
        if (fresh) {
            if (puffs != null) discard(puffs);
            puffs = new Puff[count];
            clouds.put(key, puffs);
        }
        for (int index = 0; index < count; index++) {
            var previous = puffs[index];
            if (!fresh && index % REFRESH_TICKS != phase) {
                if (!changed) continue;
                if (previous != null && !VisibilityShape.cleared(cuts, previous.point(), false)) continue;
            }
            if (previous != null) previous.particle().remove();
            puffs[index] = null;
            double height = 1.0 - 2.0 * (index + 0.5) / count;
            double width = Math.sqrt(1 - height * height);
            double angle = index * 2.399963 + serverTime * 0.011;
            double depth = index % 3 == 0 ? 0.92 : Math.cbrt((index * 37 % count) / (double) count) * 0.9;
            Vec3 point = center.add(new Vec3(width * Math.cos(angle), height, width * Math.sin(angle)).scale(radius * depth));
            if (VisibilityShape.cleared(cuts, point, false)) continue;
            var particle = puff(client, point, false);
            if (particle != null) puffs[index] = new Puff(point, particle);
        }
        if (phase != 0 || !own || shape.rank() < 2) return;
        var targets = new ArrayList<LivingEntity>();
        level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(LivingEntity.class),
                new AABB(center, center).inflate(radius), entity -> entity != viewer, targets, 32);
        for (var entity : targets) {
            if (entity == viewer || !entity.isAlive() || entity.isInvisibleTo(viewer) || entity.isSpectator()
                    || !shape.contains(entity.getEyePosition()) || entity.distanceToSqr(entity.xo, entity.yo, entity.zo) < 0.0004
                    || VisibilityShape.cleared(cuts, entity.getEyePosition(), false) || !viewer.hasLineOfSight(entity)) continue;
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, entity.getX(), entity.getEyeY(), entity.getZ(), 0, 0.04, 0);
        }
    }

    private static void rim(Minecraft client, VisibilityShape shape) {
        Vec3 axis = shape.end().subtract(shape.start());
        Vec3 side = axis.cross(Math.abs(axis.normalize().y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 up = side.cross(axis).normalize();
        int count = client.options.particles().get().getId() == 2 ? 4 : 16;
        if (shape.lane()) count = Math.min(count, 2 + (int) axis.length() * 2);
        else count *= 2;
        for (int index = 0; index < count; index++) {
            double along = (index + 0.5) / count;
            double width = shape.startRadius() + (shape.radius() - shape.startRadius()) * along;
            double angle = index * 2.4 + serverTime * 0.1;
            Vec3 edge = side.scale(Math.cos(angle) * width).add(up.scale(Math.sin(angle) * width));
            Vec3 point = shape.start().add(axis.scale(along)).add(edge);
            if (client.gameRenderer.getMainCamera().getPosition().distanceToSqr(point) < 1.0) continue;
            var particle = puff(client, point, true);
            if (particle != null) edges.add(particle);
        }
    }

    private static Particle puff(Minecraft client, Vec3 point, boolean edge) {
        Particle particle = client.particleEngine.createParticle(edge ? ParticleTypes.END_ROD : ParticleTypes.CLOUD,
                point.x, point.y, point.z, 0, 0, 0);
        if (particle == null) return null;
        particle.setParticleSpeed(0, 0, 0);
        particle.setLifetime(edge ? 6 : 16);
        if (edge) {
            particle.scale(0.24F);
            particle.setColor(0.56F, 0.87F, 1F);
        } else {
            particle.scale(1.25F);
            particle.setColor(0.34F, 0.31F, 0.29F);
        }
        return particle;
    }
}
