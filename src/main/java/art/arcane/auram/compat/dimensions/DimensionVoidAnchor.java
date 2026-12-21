package art.arcane.auram.compat.dimensions;

import art.arcane.auram.compat.adapt.GameplaySkillXp;
import art.arcane.auramprogression.RescueWindow;
import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.VOID_ANCHOR;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionVoidAnchor {
    private static final Map<ServerPlayer, Vec3> ANCHORS = new WeakHashMap<>();
    private static final Map<ServerPlayer, UUID> FOLLOW = new WeakHashMap<>();

    private DimensionVoidAnchor() {}

    static void install() {
        MinecraftForge.EVENT_BUS.addListener(DimensionVoidAnchor::commands);
        DimensionEffects.track(DimensionVoidAnchor::tick, player -> {
            ANCHORS.remove(player);
            FOLLOW.remove(player);
            FOLLOW.values().removeIf(player.getUUID()::equals);
        });
    }

    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("voidanchor")
                .then(Commands.literal("follow").then(Commands.argument("leader", EntityArgument.player()).executes(context -> {
                    var player = context.getSource().getPlayerOrException();
                    var leader = EntityArgument.getPlayer(context, "leader");
                    if (leader == player || player.level() != leader.level() || player.distanceToSqr(leader) > 256
                            || benefit(leader, VOID_ANCHOR) < 3 || !SandsightServer.teammates(player, leader)) {
                        tell(player, "Choose a teammate with Void Anchor III within 16 blocks.");
                        return 0;
                    }
                    FOLLOW.put(player, leader.getUUID());
                    tell(player, "Void rescue enabled. Use /voidanchor stop to leave.");
                    return 1;
                }))).then(Commands.literal("stop").executes(context -> {
                    var player = context.getSource().getPlayerOrException();
                    FOLLOW.remove(player);
                    tell(player, "Left void rescue.");
                    return 1;
                })));
    }

    static int delay(int rank) {
        return switch (rank) { case 1 -> 180; case 2 -> 120; case 3 -> 75; default -> 0; };
    }

    static boolean falling(double height, int bottom, double speed) {
        return height < bottom - 4 && speed < 0;
    }

    private static double descent(Entity entity) {
        return descent(entity.getDeltaMovement().y, entity.getY() - entity.yo, entity.fallDistance);
    }

    static double descent(double speed, double displacement, float fallDistance) {
        if (speed > 0 || displacement > 0) return 0;
        return Math.min(Math.min(speed, displacement), -fallDistance);
    }

    private static void tick(ServerPlayer player) {
        var level = player.serverLevel();
        int bottom = level.getMinBuildHeight();
        var vehicle = player.getVehicle();
        Entity base = vehicle == null ? player : vehicle;
        if (player.tickCount % 5 != 0 && base.getY() >= bottom) return;
        int rank = benefit(player, VOID_ANCHOR);
        if (rank == 0) {
            ANCHORS.remove(player);
            return;
        }
        if (base.onGround() && safe(player, VOID_ANCHOR, base, base.position())) {
            ANCHORS.put(player, base.position());
            return;
        }
        var target = ANCHORS.get(player);
        if (target == null || DimensionEffects.remaining(player, "void_anchor") > 0 || RescueWindow.remaining(player) > 0) return;
        if (base.getY() < bottom + 5 && base.getY() >= bottom - 4) tell(player, "Void Anchor ready · " + delay(rank) + "s recovery");
        if (!falling(base.getY(), bottom, descent(base))
                || !safe(player, VOID_ANCHOR, player, target)) return;
        boolean mounted = rank >= 2 && vehicle != null && allowedMount(player, vehicle) && safe(player, VOID_ANCHOR, vehicle, target)
                && level.noCollision(player, player.getBoundingBox().move(target.subtract(base.position())));
        Vec3 from = player.position();
        if (!RescueWindow.tryRescue(player, () -> {
            if (!DimensionEffects.useCooldown(player, "void_anchor", delay(rank))) return false;
            if (mounted) {
                vehicle.moveTo(target);
                move(vehicle, Vec3.ZERO);
                vehicle.resetFallDistance();
                vehicle.positionRider(player);
                player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            } else {
                player.stopRiding();
                player.teleportTo(target.x, target.y, target.z);
            }
            move(player, Vec3.ZERO);
            player.resetFallDistance();
            return true;
        })) return;
        tell(player, "Void Anchor saved you · " + delay(rank) + "s recovery");
        if (rank == 3) rescueFriend(player, from, target);
    }

    private static boolean allowedMount(ServerPlayer player, Entity mount) {
        if (!mount.isAlive() || mount.isPassenger() || mount.getControllingPassenger() != player || mount.getPassengers().size() != 1) return false;
        if (mount instanceof AbstractHorse horse) return player.getUUID().equals(horse.getOwnerUUID());
        if (mount instanceof TamableAnimal tame) return tame.isOwnedBy(player);
        return mount instanceof Boat || mount instanceof Saddleable saddle && saddle.isSaddled();
    }

    private static void rescueFriend(ServerPlayer owner, Vec3 from, Vec3 target) {
        for (var friend : owner.serverLevel().players()) {
            if (!owner.getUUID().equals(FOLLOW.get(friend)) || !GameplaySkillXp.eligible(friend) || !friend.isAlive()
                    || !SandsightServer.teammates(friend, owner) || friend.isPassenger() || friend.distanceToSqr(from) > 256
                    || friend.onGround() || !falling(friend.getY(), friend.level().getMinBuildHeight(), descent(friend))) continue;
            for (var facing : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                var landing = target.relative(facing, 2);
                if (!safe(owner, VOID_ANCHOR, friend, landing) || !owner.level().mayInteract(friend, net.minecraft.core.BlockPos.containing(landing))
                        || !VisibilityFields.loaded(owner.serverLevel(), friend.getBoundingBox().move(landing.subtract(friend.position())))
                        || owner.level().dimension().location().equals(DimensionSkill.NIGHTOWL.level)
                        && !DimensionTwilight.allows(friend, net.minecraft.core.BlockPos.containing(landing))) continue;
                if (RescueWindow.tryRescue(friend, () -> {
                    friend.teleportTo(landing.x, landing.y, landing.z);
                    move(friend, Vec3.ZERO);
                    friend.resetFallDistance();
                    return true;
                })) return;
            }
        }
    }
}
