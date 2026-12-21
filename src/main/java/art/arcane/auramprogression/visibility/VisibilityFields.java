package art.arcane.auramprogression.visibility;

import art.arcane.adapt.platform.value.Id;
import art.arcane.auramprogression.AuramProgression;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.ToIntFunction;

import static art.arcane.auramprogression.visibility.VisibilityShape.Kind;

@Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID)
public final class VisibilityFields {
    private static final Map<ServerLevel, VisibilityFields> LEVELS = new IdentityHashMap<>();
    private static final int RANGE = 48;
    private static final int MAX_TRAIL = 8;
    private final List<VisibilityShape> fields = new ArrayList<>();
    private final Map<UUID, List<VisibilityShape>> sent = new HashMap<>();
    private static ToIntFunction<ServerPlayer> smokeRank = player -> 0;
    private static ToIntFunction<ServerPlayer> ventRank = player -> 0;

    private VisibilityFields() {}

    public static void smokeAccess(ToIntFunction<ServerPlayer> rank) {
        smokeRank = rank;
    }

    public static void ventAccess(ToIntFunction<ServerPlayer> rank) {
        ventRank = rank;
    }

    public static VisibilityShape owned(ServerPlayer player, Kind kind) {
        var state = LEVELS.get(player.serverLevel());
        if (state == null) return null;
        for (var field : state.fields) {
            if (field.kind() == kind && field.owner().equals(player.getUUID()) && field.expires() > player.level().getGameTime()) return field;
        }
        return null;
    }

    public static boolean publish(ServerPlayer player, VisibilityShape shape, BooleanSupplier spend) {
        ServerLevel level = player.serverLevel();
        if ((shape.kind() != Kind.ASH && shape.kind() != Kind.VENT) || !player.isAlive() || player.isSpectator()
                || !shape.owner().equals(player.getUUID()) || !loaded(level, shape)) return false;
        var state = LEVELS.computeIfAbsent(level, ignored -> new VisibilityFields());
        var previous = owned(player, shape.kind());
        if (shape.kind() == Kind.ASH && previous != null) return false;
        if (state.fields.stream().filter(other -> other.kind() == shape.kind() && !other.owner().equals(shape.owner())
                && other.start().distanceToSqr(shape.start()) <= 4 * RANGE * RANGE).count() >= VisibilityShape.MAX_VENTS) return false;
        if (!spend.getAsBoolean()) return false;
        state.fields.removeIf(other -> other.kind() == shape.kind() && other.owner().equals(shape.owner()));
        state.fields.add(shape);
        return true;
    }

    public static void stop(ServerPlayer player, Kind kind) {
        var state = LEVELS.get(player.serverLevel());
        if (state != null) state.fields.removeIf(field -> field.kind() == kind && field.owner().equals(player.getUUID()));
    }

    public static void stop(ServerPlayer owner, String adaptationId) {
        var state = LEVELS.get(owner.serverLevel());
        if (state != null) state.fields.removeIf(field -> field.lane() && field.owner().equals(owner.getUUID())
                && field.adaptationId().equals(adaptationId));
    }

    public static boolean clear(ServerPlayer owner, String adaptationId, int rank, Vec3 start, Vec3 end,
                                float radius, int ticks, boolean shared) {
        return clear(owner, adaptationId, rank, start, end, radius, ticks, shared, Kind.CLEAR);
    }

    public static boolean clearCone(ServerPlayer owner, String adaptationId, int rank, Vec3 start, Vec3 end,
                                    float radius, int ticks, boolean shared) {
        return clear(owner, adaptationId, rank, start, end, radius, ticks, shared, Kind.CONE);
    }

    private static boolean clear(ServerPlayer owner, String adaptationId, int rank, Vec3 start, Vec3 end,
                                 float radius, int ticks, boolean shared, Kind kind) {
        if (!owner.server.isSameThread() || !owner.isAlive() || owner.isSpectator() || owner.isRemoved()
                || !validLane(owner.getEyePosition(), start, end, rank, radius, ticks)
                || ResourceLocation.tryParse(adaptationId) == null || !adaptationId.contains(":")) return false;
        var level = owner.serverLevel();
        if (!level.getWorldBorder().isWithinBounds(BlockPos.containing(start))) return false;
        var clipped = clippedEnd(owner, start, end);
        if (clipped == null) return false;
        var lane = VisibilityShape.lane(kind, owner.getUUID(), adaptationId, start, end, clipped, radius, rank,
                level.getGameTime() + ticks, shared);
        if (!loaded(level, lane) || !allowed(owner, lane)) return false;
        var state = LEVELS.computeIfAbsent(level, ignored -> new VisibilityFields());
        return state.addLane(lane, level.getGameTime());
    }

    static boolean validLane(Vec3 eye, Vec3 start, Vec3 end, int rank, float radius, int ticks) {
        double distance = start.distanceToSqr(end);
        return eye.distanceToSqr(start) <= 32 * 32 && distance >= 0.01 && distance <= 16 * 16
                && rank >= 1 && rank <= 3 && radius > 0 && radius <= 4 && ticks >= 1 && ticks <= 1200;
    }

    private static boolean allowed(ServerPlayer owner, VisibilityShape lane) {
        String key = lane.adaptationId();
        int slash = key.indexOf('/');
        if (slash <= key.indexOf(':') + 1 || slash == key.length() - 1) return false;
        var id = Id.parse(key);
        if (VisibilityAccess.rank(owner, Id.parse(key.substring(0, slash)), id) < lane.rank()) return false;
        int steps = (int) Math.ceil(lane.start().distanceTo(lane.end()) * 2);
        for (int step = 0; step <= steps; step++) {
            if (!VisibilityAccess.permits(owner, id, lane.start().lerp(lane.end(), (double) step / steps))) return false;
        }
        return true;
    }

    private boolean addLane(VisibilityShape lane, long now) {
        int trail = 0;
        int nearby = 0;
        VisibilityShape first = null;
        VisibilityShape replace = null;
        for (var field : fields) {
            if (!field.lane() || field.expires() <= now) continue;
            if (field.owner().equals(lane.owner()) && field.adaptationId().equals(lane.adaptationId())) {
                if (first == null) first = field;
                if (field.start().equals(lane.start()) && field.shared() == lane.shared()) replace = field;
                trail++;
            }
            if (field.start().distanceToSqr(lane.start()) <= 4 * RANGE * RANGE) nearby++;
        }
        if (replace == null && trail >= MAX_TRAIL) replace = first;
        if (replace != null && replace.start().distanceToSqr(lane.start()) <= 4 * RANGE * RANGE) nearby--;
        if (nearby >= VisibilityShape.MAX_LANES) return false;
        if (replace != null) fields.remove(replace);
        fields.add(lane);
        return true;
    }

    public static boolean inVent(ServerLevel level, Vec3 point) {
        var state = LEVELS.get(level);
        if (state == null) return false;
        for (var field : state.fields) {
            if (field.kind() == Kind.VENT && field.expires() > level.getGameTime() && field.contains(point)) return true;
        }
        return false;
    }

    public static boolean smoky(ServerLevel level, Vec3 from, Vec3 to) {
        return from.distanceToSqr(to) <= 18 * 18 && loaded(level, new AABB(from, to))
                && VaporSight.intersects(level, from, to, point -> inVent(level, point));
    }

    public static Vec3 clippedEnd(ServerPlayer player, Vec3 start, Vec3 end) {
        ServerLevel level = player.serverLevel();
        if (!loaded(level, new AABB(start, end)) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(end))) return null;
        HitResult result = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return result.getLocation().distanceToSqr(start) < 0.01 ? null : result.getLocation();
    }

    private static boolean loaded(ServerLevel level, VisibilityShape field) {
        return loaded(level, new AABB(field.start(), field.end()).inflate(field.radius()));
    }

    public static boolean loaded(ServerLevel level, AABB box) {
        return level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ));
    }

    public static boolean ordinary(LivingEntity mob) {
        return mob instanceof Mob && mob instanceof Enemy && !(mob instanceof Warden) && !mob.getType().is(Tags.EntityTypes.BOSSES);
    }

    public static boolean blocked(LivingEntity observer, Entity target) {
        if (!(target instanceof ServerPlayer player) || !(observer.level() instanceof ServerLevel level)) return false;
        if (art.arcane.auram.compat.dimensions.DimensionSight.blocked(observer, player)) return true;
        var state = LEVELS.get(level);
        return state != null && ordinary(observer) && VisibilityShape.blocks(state.fields, player.getUUID(),
                observer.getEyePosition(), player.getEyePosition(), level.getGameTime());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void targeting(LivingChangeTargetEvent event) {
        if (blocked(event.getEntity(), event.getNewTarget())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void pursuit(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !LEVELS.containsKey(level)) return;
        if (blocked(mob, mob.getTarget())) {
            mob.setTarget(null);
            mob.getNavigation().stop();
        }
        var brain = mob.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET) && blocked(mob, brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null))) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            mob.getNavigation().stop();
        }
    }

    private static boolean valid(ServerLevel level, VisibilityShape field) {
        if (field.expires() <= level.getGameTime() || !loaded(level, field)) return false;
        if (!(level.getPlayerByUUID(field.owner()) instanceof ServerPlayer owner) || !owner.isAlive() || owner.isSpectator()) return false;
        return switch (field.kind()) {
            case ASH -> smokeRank.applyAsInt(owner) >= field.rank();
            case VENT, CLEAR, CONE -> {
                Vec3 stop = clippedEnd(owner, field.start(), field.end());
                yield stop != null && stop.distanceToSqr(field.end()) < 0.0001
                        && (field.lane() ? allowed(owner, field) : ventRank.applyAsInt(owner) >= field.rank());
            }
            case WINDBREAK -> false;
        };
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var state = LEVELS.get(level);
        if (state == null) return;
        state.fields.removeIf(field -> !valid(level, field));
        for (ServerPlayer viewer : level.players()) {
            UUID viewerId = viewer.getUUID();
            var visible = state.fields.stream().filter(field -> field.visibleTo(viewerId)
                    && field.start().distanceToSqr(viewer.position()) <= RANGE * RANGE).toList();
            if (!visible.equals(state.sent.getOrDefault(viewerId, List.of()))) {
                VisibilityNetwork.send(viewer, visible);
                if (visible.isEmpty()) state.sent.remove(viewerId);
                else state.sent.put(viewerId, visible);
            }
        }
        if (state.fields.isEmpty()) LEVELS.remove(level);
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forget(player);
    }

    @SubscribeEvent
    public static void changed(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forget(player);
    }

    @SubscribeEvent
    public static void respawned(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forget(player);
    }

    private static void forget(ServerPlayer actor) {
        AdaptActions.forget(actor);
        UUID player = actor.getUUID();
        for (var state : LEVELS.values()) {
            state.fields.removeIf(field -> field.owner().equals(player));
            state.sent.remove(player);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
    }
}
