package art.arcane.auram.compat.dimensions;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class DimensionEffects {
    private static final String COOLDOWNS = "AuramDimensionCooldowns";
    private static final List<Consumer<ServerPlayer>> TICKS = new ArrayList<>();
    private static final List<Consumer<ServerPlayer>> CLEANUP = new ArrayList<>();

    private DimensionEffects() {}

    static void install() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(DimensionPlatforms::tick);
        bus.addListener(DimensionPlatforms::unload);
        CLEANUP.add(DimensionPlatforms::leave);
        bus.addListener(DimensionSight::pursuit);
        DimensionEarthling.install();
        DimensionHellscape.install();
        DimensionPearls.install();
        DimensionVoidAnchor.install();
        DimensionLevitation.install();
        if (DimensionSkill.HEAVENLY.available()) DimensionHeavenly.install();
        if (DimensionSkill.NIGHTOWL.available()) {
            DimensionNightowl.install();
            DimensionMirrors.install();
        }
        if (DimensionSkill.SOUL.available()) {
            bus.addListener(EventPriority.LOWEST, DimensionSonic::block);
            DimensionSound.install();
            DimensionEcho.install();
        }
        if (DimensionSkill.UMBRAL.available()) {
            DimensionGloam.install();
            DimensionVeil.install();
            DimensionShadow.install();
        }
        if (DimensionSkill.ARID.available()) {
            SandsightServer.install();
            DimensionDuneSurf.install();
            bus.addListener(EventPriority.LOWEST, DimensionScarabGuard::shield);
            bus.addListener(EventPriority.LOWEST, DimensionScarabGuard::intercept);
            track(DimensionSight::tick, DimensionSight::forget);
            track(DimensionScarabGuard::tick, DimensionScarabGuard::stop);
            CLEANUP.add(SandsightServer::leave);
            CLEANUP.add(DimensionDuneSurf::stop);
        }
        bus.addListener(DimensionEffects::tick);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> leave(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> leave(event.getEntity()));
        bus.addListener((PlayerEvent.Clone event) -> leave(event.getOriginal()));
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> leave(event.getEntity()));
    }

    static void track(Consumer<ServerPlayer> tick, Consumer<ServerPlayer> leave) {
        TICKS.add(tick);
        CLEANUP.add(leave);
    }

    private static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || !player.isAlive()) return;
        for (var tick : TICKS) tick.accept(player);
    }

    private static void leave(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) CLEANUP.forEach(cleanup -> cleanup.accept(player));
    }

    static int remaining(ServerPlayer player, String key) {
        long until = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(COOLDOWNS).getLong(key);
        return (int) Math.max(0, until - player.server.overworld().getGameTime());
    }

    static boolean useCooldown(ServerPlayer player, String key, int seconds) {
        if (remaining(player, key) > 0) return false;
        var data = player.getPersistentData();
        var persistent = data.getCompound(Player.PERSISTED_NBT_TAG);
        var cooldowns = persistent.getCompound(COOLDOWNS);
        cooldowns.putLong(key, player.server.overworld().getGameTime() + seconds * 20L);
        persistent.put(COOLDOWNS, cooldowns);
        data.put(Player.PERSISTED_NBT_TAG, persistent);
        return true;
    }
}
