package art.arcane.auram.compat.dimensions;

import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.PEARL_SKIN;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionPearls {
    private static final Map<ServerPlayer, Throw> THROWS = new WeakHashMap<>();
    private static final Map<ServerPlayer, DimensionPearls> FLIGHTS = new WeakHashMap<>();
    private final ThrownEnderpearl pearl;
    private final Throw payment;
    private boolean paid;
    private boolean checked;
    private boolean automatic;
    private Vec3 velocity;
    private long expiry;

    private record Throw(ItemStack source, ItemStack before, long tick) {}
    enum Brake { RECALL, SUSPEND, RELEASE, SAFE }

    private DimensionPearls(ThrownEnderpearl pearl, Throw payment) {
        this.pearl = pearl;
        this.payment = payment;
    }

    static Brake choice(int rank, boolean crouching, float pitch, boolean suspended) {
        if (rank < 2 || !crouching) return Brake.RECALL;
        if (rank == 3 && pitch < -55) return Brake.SAFE;
        return suspended ? Brake.RELEASE : Brake.SUSPEND;
    }

    static void install() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, DimensionPearls::prepare);
        bus.addListener(EventPriority.LOWEST, DimensionPearls::track);
        bus.addListener(EventPriority.LOWEST, DimensionPearls::impact);
        bus.addListener(EventPriority.LOWEST, DimensionPearls::landing);
        bus.addListener(DimensionPearls::tick);
        DimensionEffects.track(player -> {
            THROWS.remove(player);
            var flight = FLIGHTS.get(player);
            if (flight != null) flight.checkPayment();
        }, player -> {
            THROWS.remove(player);
            var flight = FLIGHTS.remove(player);
            if (flight != null) flight.release();
        });
        action(PEARL_SKIN, (player, rank) -> {
            var flight = FLIGHTS.get(player);
            if (flight == null || !flight.valid(player)) return null;
            return switch (choice(rank, player.isShiftKeyDown(), player.getXRot(), flight.velocity != null)) {
                case RECALL -> "Recall pearl · Free";
                case SAFE -> "Wait for safe landing · Free";
                case SUSPEND -> "Suspend pearl · 10s · Free";
                case RELEASE -> "Release pearl · Free";
            };
        }, (player, rank) -> {
            var flight = FLIGHTS.get(player);
            if (flight == null || !flight.valid(player)) return;
            switch (choice(rank, player.isShiftKeyDown(), player.getXRot(), flight.velocity != null)) {
                case RECALL -> flight.recall(player);
                case SUSPEND -> flight.pause();
                case RELEASE -> flight.release();
                case SAFE -> {
                    flight.automatic = true;
                    flight.release();
                    tell(player, "Pearl will wait for safe footing or return.");
                }
            }
        });
    }

    private static void prepare(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getItemStack().is(Items.ENDER_PEARL)
                && !player.getAbilities().instabuild && benefit(player, PEARL_SKIN) > 0) {
            THROWS.put(player, new Throw(event.getItemStack(), event.getItemStack().copy(), player.level().getGameTime()));
        }
    }

    private static void track(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getEntity() instanceof ThrownEnderpearl pearl)
                || !(pearl.getOwner() instanceof ServerPlayer player) || benefit(player, PEARL_SKIN) == 0) return;
        var payment = THROWS.remove(player);
        if (payment == null || payment.tick != player.level().getGameTime() || !player.getCooldowns().isOnCooldown(Items.ENDER_PEARL)) return;
        var previous = FLIGHTS.put(player, new DimensionPearls(pearl, payment));
        if (previous != null) previous.release();
    }

    private boolean valid(ServerPlayer player) {
        return pearl.isAlive() && pearl.getOwner() == player && pearl.level() == player.level() && pearl.distanceToSqr(player) <= 128 * 128
                && player.serverLevel().getEntity(pearl.getUUID()) == pearl && permits(player, PEARL_SKIN, pearl.position());
    }

    private void checkPayment() {
        if (checked) return;
        checked = true;
        paid = payment.source.getCount() == payment.before.getCount() - 1;
    }

    private void recall(ServerPlayer player) {
        if (!FLIGHTS.remove(player, this)) return;
        checkPayment();
        pearl.discard();
        if (paid) player.getInventory().placeItemBackInInventory(payment.before.copyWithCount(1));
        tell(player, "Pearl recalled.");
    }

    private void pause() {
        if (velocity != null) return;
        velocity = pearl.getDeltaMovement();
        expiry = pearl.level().getGameTime() + 200;
        move(pearl, Vec3.ZERO);
    }

    private void release() {
        if (velocity != null && pearl.isAlive()) move(pearl, velocity);
        velocity = null;
    }

    private static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !(event.level instanceof ServerLevel level) || FLIGHTS.isEmpty()) return;
        for (var player : level.players()) {
            var flight = FLIGHTS.get(player);
            if (flight == null) continue;
            var pearl = flight.pearl;
            int rank = benefit(player, PEARL_SKIN);
            if (rank == 0 || !flight.valid(player)) {
                FLIGHTS.remove(player);
                flight.release();
                continue;
            }
            if (rank < 3) flight.automatic = false;
            if (rank < 2) flight.release();
            if (flight.automatic && (pearl.getY() <= level.getMinBuildHeight() + 3 || pearl.distanceToSqr(player) > 124 * 124)) {
                flight.recall(player);
            } else if (flight.velocity != null) {
                if (level.getGameTime() >= flight.expiry) flight.recall(player);
                else {
                    move(pearl, Vec3.ZERO);
                    if (level.getGameTime() % 4 == 0) mark(player, ParticleTypes.REVERSE_PORTAL, pearl.position());
                    if (flight.automatic && safe(player, PEARL_SKIN, player, Vec3.atBottomCenterOf(pearl.blockPosition()))) {
                        flight.release();
                        move(pearl, new Vec3(0, -0.15, 0));
                    }
                }
            }
        }
    }

    @SuppressWarnings("removal")
    private static void impact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof ThrownEnderpearl pearl) || !(pearl.getOwner() instanceof ServerPlayer player)) return;
        var flight = FLIGHTS.get(player);
        if (flight == null || pearl != flight.pearl || !flight.automatic || benefit(player, PEARL_SKIN) != 3) return;
        if (event.getRayTraceResult() instanceof BlockHitResult hit && hit.getDirection() == Direction.UP
                && safe(player, PEARL_SKIN, player, hit.getLocation())) {
            pearl.setPos(hit.getLocation());
            return;
        }
        event.setCanceled(true);
        if (flight.valid(player)) flight.pause();
        else flight.recall(player);
    }

    private static void landing(EntityTeleportEvent.EnderPearl event) {
        var player = event.getPlayer();
        var flight = FLIGHTS.get(player);
        if (flight == null || flight.pearl != event.getPearlEntity() || !flight.automatic || benefit(player, PEARL_SKIN) != 3) return;
        if (!safe(player, PEARL_SKIN, player, new Vec3(event.getTargetX(), event.getTargetY(), event.getTargetZ()))) {
            event.setCanceled(true);
            flight.recall(player);
        }
    }
}
