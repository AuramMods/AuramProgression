package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.QUIET_SOLES;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionSound {
    private static final Map<ServerPlayer, DimensionSound> RECORDERS = new WeakHashMap<>();
    private record Beat(GameEvent event, long tick, double distance) {}
    private final ArrayDeque<Beat> beats = new ArrayDeque<>();
    private final boolean crossing;
    private final long until;
    private Vec3 previous;
    private Vec3 start;
    private Vec3 end;
    private double length;
    private long offset;

    private DimensionSound(boolean crossing, long now) {
        this.crossing = crossing;
        until = now + 160;
    }

    static void install() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, DimensionSound::catchStep);
        DimensionEffects.track(DimensionSound::tick, RECORDERS::remove);
        action(QUIET_SOLES, (player, rank) -> {
            var recorder = RECORDERS.get(player);
            if (recorder == null) return rank == 3 && player.isShiftKeyDown() ? "Record crossing · 8s" : "Catch next step · Free";
            if (recorder.end != null || recorder.beats.isEmpty() || rank == 1) return "Stop Stolen Sound";
            return "Throw " + recorder.beats.size() + " captured vibration(s) · Free";
        }, DimensionSound::use);
    }

    static boolean recording(boolean crossing, int count, long remaining) {
        return crossing ? count < 16 && remaining > 0 : count == 0;
    }

    static Vec3 destination(Vec3 start, Vec3 end, double length, double distance) {
        return length < 0.01 ? end : start.lerp(end, distance / length);
    }

    private static void use(ServerPlayer player, int rank) {
        var recorder = RECORDERS.get(player);
        long now = player.level().getGameTime();
        if (recorder == null) {
            RECORDERS.put(player, new DimensionSound(rank == 3 && player.isShiftKeyDown(), now));
        } else if (recorder.end != null || recorder.beats.isEmpty() || rank < 2 || recorder.crossing && rank < 3) {
            RECORDERS.remove(player);
        } else {
            var eye = player.getEyePosition();
            var hit = VisibilityFields.clippedEnd(player, eye, eye.add(player.getLookAngle().scale(12)));
            if (hit == null || !route(player, QUIET_SOLES, eye, hit)) return;
            recorder.start = eye;
            recorder.end = hit.lerp(eye, 0.02);
            recorder.offset = now - recorder.beats.getFirst().tick;
        }
    }

    private static void catchStep(VanillaGameEvent event) {
        if (RECORDERS.isEmpty() || !(event.getCause() instanceof ServerPlayer player)) return;
        var recorder = RECORDERS.get(player);
        if (recorder == null || recorder.end != null) return;
        var type = event.getVanillaEvent();
        if (type != GameEvent.STEP && type != GameEvent.SWIM && type != GameEvent.SPLASH && type != GameEvent.HIT_GROUND) return;
        long now = player.level().getGameTime();
        var point = event.getEventPosition();
        if (!recording(recorder.crossing, recorder.beats.size(), recorder.until - now) || player.distanceToSqr(point) > 4
                || benefit(player, QUIET_SOLES) < (recorder.crossing ? 3 : 1) || !permits(player, QUIET_SOLES, point)) return;
        event.setCanceled(true);
        if (recorder.previous != null) recorder.length += recorder.previous.distanceTo(point);
        recorder.previous = point;
        recorder.beats.addLast(new Beat(type, now, recorder.length));
        if (recorder.beats.size() == 1) tell(player, "Vibration caught.");
    }

    private static void tick(ServerPlayer player) {
        var recorder = RECORDERS.get(player);
        if (recorder == null) return;
        int rank = benefit(player, QUIET_SOLES);
        long now = player.level().getGameTime();
        if (rank == 0 || recorder.crossing && rank < 3 || recorder.end != null && rank < 2
                || recorder.crossing && recorder.beats.isEmpty() && now >= recorder.until) {
            RECORDERS.remove(player);
            return;
        }
        if (recorder.end == null) {
            if (rank == 1 && !recorder.beats.isEmpty()) RECORDERS.remove(player);
            return;
        }
        while (!recorder.beats.isEmpty() && recorder.beats.getFirst().tick + recorder.offset <= now) {
            var beat = recorder.beats.removeFirst();
            var point = destination(recorder.start, recorder.end, recorder.length, beat.distance);
            var eye = player.getEyePosition();
            if (!canReplay(player, eye, point)) {
                RECORDERS.remove(player);
                return;
            }
            var sound = beat.event == GameEvent.SPLASH || beat.event == GameEvent.SWIM ? SoundEvents.PLAYER_SPLASH
                    : beat.event == GameEvent.HIT_GROUND ? SoundEvents.PLAYER_SMALL_FALL : SoundEvents.STONE_STEP;
            var level = player.serverLevel();
            level.gameEvent(beat.event, point, new GameEvent.Context(null, null));
            level.playSound(null, point.x, point.y, point.z, sound, SoundSource.PLAYERS, 1, 1);
            level.sendParticles(ParticleTypes.SONIC_BOOM, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        if (recorder.beats.isEmpty()) RECORDERS.remove(player);
    }

    private static boolean canReplay(ServerPlayer player, Vec3 eye, Vec3 point) {
        double distance = eye.distanceToSqr(point);
        if (distance > 144 || !permits(player, QUIET_SOLES, point) || !route(player, QUIET_SOLES, eye, point)) return false;
        if (distance < 0.01) return true;
        var hit = VisibilityFields.clippedEnd(player, eye, point);
        return hit != null && hit.distanceToSqr(point) <= 0.001;
    }
}
