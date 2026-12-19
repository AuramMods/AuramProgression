package art.arcane.auram.client.adapt;

import art.arcane.adapt.api.insight.InsightKind;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.ui.UiProjection;
import art.arcane.auram.compat.adapt.InsightFocusNetwork;
import it.unimi.dsi.fastutil.ints.Int2BooleanOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.Set;
import java.util.function.IntPredicate;

/** Client-tracked creatures for the compact bars and local Insight focus. */
public final class InsightEntityBars {
    public static final int WIDTH = 50;
    public static final double HEAD_CLEARANCE = 0.65D;
    public static final double MARK_RANGE = 24D;
    private static final int FOCUS_REFRESH_TICKS = 40;

    private final Int2BooleanOpenHashMap lineOfSight = new Int2BooleanOpenHashMap();
    private ClientLevel level;
    private Player viewer;
    private int tick;
    private List<LivingEntity> nearby;
    private double queryRange;
    private Connection focusConnection;
    private UUID sentFocus;
    private int lastSentTick = Integer.MIN_VALUE;

    public boolean update(Minecraft minecraft) {
        if (level != minecraft.level || viewer != minecraft.player
                || viewer != null && tick != viewer.tickCount) {
            if (level != minecraft.level || viewer != minecraft.player) {
                sentFocus = null;
                lastSentTick = Integer.MIN_VALUE;
            }
            level = minecraft.level;
            viewer = minecraft.player;
            tick = viewer == null ? 0 : viewer.tickCount;
            nearby = null;
            lineOfSight.clear();
        }
        return level != null && viewer != null;
    }

    public List<LivingEntity> nearby(UiCamera camera, double range) {
        if (nearby == null || queryRange < range) {
            queryRange = range;
            Vec3 origin = new Vec3(camera.x(), camera.y(), camera.z());
            nearby = level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, origin).inflate(range));
        }
        return nearby;
    }

    public boolean tracks(LivingEntity entity) {
        return entity != null && level.getEntity(entity.getId()) == entity;
    }

    public LivingEntity select(UiCamera camera, float partialTick, int width, int height,
                               Set<InsightKind> targets, double range, LivingEntity retained) {
        if (range <= 0D || targets.isEmpty()) return null;
        Vec3 eye = new Vec3(camera.x(), camera.y(), camera.z());
        Vec3 forward = Vec3.directionFromRotation(camera.pitch(), camera.yaw());
        Vec3 end = eye.add(forward.scale(range));
        LivingEntity selected = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (var entity : nearby(camera, Math.max(MARK_RANGE, range))) {
            AABB box = entity.getBoundingBox().move(entity.getPosition(partialTick).subtract(entity.position()));
            double score = InsightAim.score(box, eye, forward, end, range, entity == retained);
            if (score < bestScore && visible(entity, camera, partialTick, width, height, targets)) {
                selected = entity;
                bestScore = score;
            }
        }
        return selected;
    }

    public void sendFocus(Connection connection, LivingEntity selected) {
        if (focusConnection != connection) {
            focusConnection = connection;
            sentFocus = null;
            lastSentTick = Integer.MIN_VALUE;
        }
        if (level == null || !InsightFocusNetwork.supported(connection)) return;
        UUID target = selected == null ? null : selected.getUUID();
        if (tick == lastSentTick || Objects.equals(target, sentFocus)
                && (target == null || tick - lastSentTick < FOCUS_REFRESH_TICKS)) return;
        InsightFocusNetwork.sendFocus(level.dimension().location(), target);
        sentFocus = target;
        lastSentTick = tick;
    }

    public boolean visible(LivingEntity entity, UiCamera camera, float partialTick, int width, int height,
                           Set<InsightKind> targets) {
        if (entity == null || entity == viewer || entity instanceof ArmorStand || !entity.isAlive()
                || entity.isSpectator() || entity.isInvisible() || !targets.contains(kind(entity))) return false;
        Vec3 position = entity.getPosition(partialTick);
        var head = UiProjection.project(camera, position.x, position.y + entity.getBbHeight() + HEAD_CLEARANCE,
                position.z, width, height);
        return head != null && head.x() >= 0 && head.x() <= width && head.y() >= 0 && head.y() <= height
                && lineOfSight.computeIfAbsent(entity.getId(), (IntPredicate) ignored -> viewer.hasLineOfSight(entity));
    }

    public static InsightKind kind(LivingEntity entity) {
        if (entity instanceof Player) return InsightKind.PLAYER;
        return entity instanceof Enemy ? InsightKind.HOSTILE : InsightKind.PASSIVE;
    }
}
