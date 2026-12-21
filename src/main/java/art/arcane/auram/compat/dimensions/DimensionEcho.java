package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.SOUL_INSULATION;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionEcho {
    static final int RAYS = 32;
    private static final ResourceLocation REINFORCED = ResourceLocation.fromNamespaceAndPath("deeperdarker", "reinforced_echo_shard");
    private static final Map<ServerPlayer, Noise> LISTENERS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Scan> SCANS = new WeakHashMap<>();
    private record Noise(Vec3 point, long until) {}
    private record Scan(Vec3 origin, byte[] ranges, long until, int rank) {}
    record Frame(ResourceLocation dimension, Vec3 origin, byte[] ranges, List<Vec3> movement) {
        void write(FriendlyByteBuf out) {
            out.writeResourceLocation(dimension);
            out.writeVector3f(origin.toVector3f());
            out.writeBytes(ranges);
            out.writeCollection(movement, (buffer, point) -> buffer.writeVector3f(point.toVector3f()));
        }

        static Frame read(FriendlyByteBuf in) {
            var dimension = in.readResourceLocation();
            var origin = new Vec3(in.readVector3f());
            var ranges = new byte[RAYS];
            in.readBytes(ranges);
            return new Frame(dimension, origin, ranges, in.readList(buffer -> new Vec3(buffer.readVector3f())));
        }
    }

    private DimensionEcho() {}

    static void install() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, DimensionEcho::heard);
        DimensionEffects.track(DimensionEcho::tick, player -> {
            LISTENERS.remove(player);
            SCANS.remove(player);
        });
        action(SOUL_INSULATION, (player, rank) -> {
            if (!shard(player)) return null;
            if (rank == 3 && player.isShiftKeyDown()) return recent(player) != null ? "Map last sound · Silent · 2s" : null;
            return "Tap shard · Audible · 2s";
        }, DimensionEcho::tap);
    }

    private static boolean shard(ServerPlayer player) {
        return player.isHolding(stack -> stack.is(Items.ECHO_SHARD) || REINFORCED.equals(ForgeRegistries.ITEMS.getKey(stack.getItem())));
    }

    private static void heard(PlayLevelSoundEvent event) {
        if (LISTENERS.isEmpty() || !(event.getLevel() instanceof ServerLevel level) || event.getSound() == null || event.getNewVolume() <= 0) return;
        Vec3 point = event instanceof PlayLevelSoundEvent.AtPosition sound ? sound.getPosition()
                : event instanceof PlayLevelSoundEvent.AtEntity sound ? sound.getEntity().position() : null;
        if (point == null) return;
        double range = Math.min(12, event.getSound().value().getRange(event.getNewVolume()));
        for (var entry : LISTENERS.entrySet()) {
            var player = entry.getKey();
            if (player.level() == level && player.distanceToSqr(point) <= range * range) entry.setValue(new Noise(point, level.getGameTime() + 100));
        }
    }

    private static Vec3 recent(ServerPlayer player) {
        var noise = LISTENERS.get(player);
        return noise != null && noise.until > player.level().getGameTime() && player.distanceToSqr(noise.point) <= 144
                && permits(player, SOUL_INSULATION, noise.point) ? noise.point : null;
    }

    static Vec3 direction(int index) {
        double angle = index * Math.PI * 2 / RAYS;
        return new Vec3(Math.sin(angle), 0, -Math.cos(angle));
    }

    static byte[] survey(java.util.function.ToDoubleFunction<Vec3> range) {
        byte[] ranges = new byte[RAYS];
        for (int ray = 0; ray < RAYS; ray++) ranges[ray] = (byte) Math.floor(Math.min(12, Math.max(0, range.applyAsDouble(direction(ray)))) * 4);
        return ranges;
    }

    private static void tap(ServerPlayer player, int rank) {
        boolean silent = rank == 3 && player.isShiftKeyDown();
        Vec3 origin = silent ? recent(player) : player.getEyePosition();
        var level = player.serverLevel();
        if (!shard(player) || origin == null || !permits(player, SOUL_INSULATION, origin)) return;
        if (level.getMaxLocalRawBrightness(BlockPos.containing(origin)) > 7 && !player.hasEffect(MobEffects.DARKNESS)) {
            tell(player, "Use Echo Map in darkness.");
            return;
        }
        if (!DimensionEffects.useCooldown(player, SOUL_INSULATION.id.path(), 2)) return;
        if (!silent) {
            level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1, 0.65f);
            level.gameEvent(GameEvent.INSTRUMENT_PLAY, origin, GameEvent.Context.of(player));
        } else LISTENERS.put(player, new Noise(Vec3.ZERO, 0));
        var ranges = survey(direction -> {
            var stop = VisibilityFields.clippedEnd(player, origin, origin.add(direction.scale(12)));
            return stop != null && route(player, SOUL_INSULATION, origin, stop) ? origin.distanceTo(stop) : 0;
        });
        int longest = 0;
        for (int index = 1; index < RAYS; index++) if (ranges[index] > ranges[longest]) longest = index;
        var facing = net.minecraft.core.Direction.getNearest(direction(longest).x, 0, direction(longest).z);
        tell(player, ranges[longest] == 0 ? "No opening heard." : "Longest opening: " + ranges[longest] / 4.0 + "m " + facing.getName());
        SCANS.put(player, new Scan(origin, ranges, level.getGameTime() + 60, rank));
    }

    private static void tick(ServerPlayer player) {
        if (player.tickCount % 5 != 0) return;
        int rank = benefit(player, SOUL_INSULATION);
        if (rank == 3) LISTENERS.putIfAbsent(player, new Noise(Vec3.ZERO, 0));
        else LISTENERS.remove(player);
        var scan = SCANS.get(player);
        if (scan == null) return;
        if (rank < scan.rank || player.level().getGameTime() >= scan.until || player.distanceToSqr(scan.origin) > 196
                || !permits(player, SOUL_INSULATION, scan.origin) || !SOUL_INSULATION.markers(player)) {
            SCANS.remove(player);
            return;
        }
        List<Vec3> movement = new ArrayList<>();
        if (rank >= 2) {
            for (var mob : player.level().getEntitiesOfClass(LivingEntity.class, AABB.ofSize(scan.origin, 24, 24, 24)).stream().limit(64).toList()) {
                if (mob == player || mob instanceof net.minecraft.world.entity.player.Player || !mob.isAlive() || mob.isInvisibleTo(player)
                        || mob.distanceToSqr(scan.origin) > 144 || mob.position().distanceToSqr(mob.xo, mob.yo, mob.zo) < 0.0001
                        || !permits(player, SOUL_INSULATION, mob.position())) continue;
                movement.add(mob.position());
                if (movement.size() == 12) break;
            }
        }
        DimensionPlatforms.echo(player, new Frame(player.level().dimension().location(), scan.origin, scan.ranges, movement));
    }
}
