package art.arcane.auram.playtest;

import art.arcane.adapt.platform.value.Id;
import art.arcane.auramprogression.RescueWindow;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

import static art.arcane.auram.playtest.DimensionExpedition.supported;
import static art.arcane.auram.playtest.DimensionIntegration.*;
import static art.arcane.auram.playtest.Playtest.*;

final class DimensionSkies {
    private static final Id SKY = Id.parse("auram:heavenly");
    private static final Id CLOUD = Id.parse("auram:heavenly/cloudstep");
    private static final Id WIND = Id.parse("auram:heavenly/crosswind");
    private static final Id DIVE = Id.parse("auram:heavenly/sky_vanguard");
    private static final Id END = Id.parse("auram:alien");
    private static final Id ANCHOR = Id.parse("auram:alien/void_anchor");
    private static final BlockPos AIR = FEET.above(3);
    private static final BlockPos LEDGE = AIR.east(4);
    private ServerPlayer pilot;
    private ServerPlayer wing;
    private Mob guard;
    private ChestBoat boat;
    private int phase;
    private int testedOff;
    private int next;

    int phase() { return phase; }

    boolean tick(MinecraftServer server, int ticks) throws Exception {
        if (phase == 25) return true;
        if (ticks == 5) {
            pilot = join(server, "Skyward", packet -> {});
            wing = join(server, "Wingmate", packet -> {});
        }
        if (phase >= 14 && phase <= 20 && phase % 2 == 0) {
            pilot.connection.resetPosition();
            pilot.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(pilot.getX(), pilot.getY() - 0.05, pilot.getZ(), false));
            pilot.setDeltaMovement(Vec3.ZERO);
        }
        if (ticks < 30 || ticks < next || profile(pilot) == null || profile(wing) == null) return false;
        if (phase == 0 && !(enterOverworld(pilot) & enterOverworld(wing))) return false;
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("aether:the_aether")));
        next = ticks + 10;
        switch (phase) {
            case 0 -> {
                prepare(level);
                place(pilot, level, FEET, 0);
                place(wing, level, FEET.west(5), 0);
            }
            case 1 -> {
                for (var perk : List.of(CLOUD, WIND, DIVE)) locked(pilot, SKY, perk);
                pilot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
                defeat(pilot, "aether:slider", "heavenly/slider");
                defeat(pilot, "aether:valkyrie_queen", "heavenly/valkyrie_queen");
                pilot.getInventory().add(new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("aether:skyroot_log"))));
                pilot.inventoryMenu.broadcastChanges();
            }
            case 2, 6, 10 -> {
                rank(level, phase / 4 + 1);
                next = ticks + 3;
            }
            case 5, 9 -> {
                check((pilot.getDeltaMovement().y > 1) == (phase == 9), "Turn into wind at " + phase);
                next = ticks + 162;
            }
            case 3, 7, 11 -> {
                check(supported(pilot, AIR.south()) == (phase >= 7), "Sprint path at " + phase);
                check(supported(wing, AIR) == (phase == 11), "Cloud access at " + phase);
                pilot.setSprinting(false);
                place(wing, level, FEET.west(5), 0);
                glide(pilot, level, AIR.above(3));
            }
            case 4, 8, 12 -> {
                if (phase == 4 && testedOff != phase) {
                    disabledPress(pilot, WIND);
                    check(Math.abs(pilot.getDeltaMovement().x) < 0.1, "Disabled gust");
                    glide(pilot, level, AIR.above(3));
                    testedOff = phase;
                    return false;
                }
                use(WIND);
                check(pilot.getDeltaMovement().x < -1, "No sideways gust");
                pilot.setYRot(-90);
                if (phase == 12) glide(wing, level, AIR.above(3).east());
                next = ticks + 1;
            }
            case 13 -> {
                check(wing.getDeltaMovement().y > 1, "Missed shared current");
                wing.stopFallFlying();
                place(wing, level, FEET.west(5), 0);
                pilot.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
                startDive(level);
            }
            case 14, 16, 18, 20 -> {
                check(!pilot.onGround() && pilot.fallDistance > 0 && !pilot.isFallFlying() && guard.isAlive()
                        && guard.getBoundingBox().clip(pilot.getEyePosition(), pilot.getEyePosition().add(pilot.getLookAngle().scale(12))).isPresent(),
                        "Dive setup: ground=" + pilot.onGround() + " fall=" + pilot.fallDistance + " from=" + pilot.getEyePosition() + " aim=" + pilot.getLookAngle() + " target=" + guard);
                if (phase == 14 && testedOff != phase) {
                    var before = pilot.position();
                    disabledPress(pilot, DIVE);
                    check(pilot.position().equals(before) && pilot.fallDistance > 0 && !guard.hasEffect(MobEffects.WEAKNESS), "Disabled dive");
                    fall(level, LEDGE);
                    testedOff = phase;
                    return false;
                }
                use(DIVE);
                check(pilot.distanceToSqr(guard) < 2 && pilot.fallDistance == 0 && guard.hasEffect(MobEffects.WEAKNESS), "Dive landing");
                if (phase == 14) check(pilot.getDeltaMovement().y == 0, "Early kick");
                if (phase == 16) check(pilot.getDeltaMovement().y > 0.9, "No kick");
                if (phase == 18) check(pilot.getDeltaMovement().y == 0, "Third dive offered");
                if (phase == 20) {
                    check(guard.getDeltaMovement().y > 0.9, "Shield dive did not launch monster");
                    pilot.stopUsingItem();
                    next = ticks + 500;
                    LogUtils.getLogger().info("PLAYTEST D01 real Skyroot, Slider, Queen, cloud collision, sprint, sharing, elytra gust, lift, dives and shield launch passed");
                }
                guard.discard();
                if (phase == 14 || phase == 18) next = ticks + 161;
            }
            case 15, 17, 19 -> {
                if (phase != 17) purchase(pilot, SKY, DIVE, phase == 15 ? 2 : 3);
                startDive(level);
                if (phase == 19) {
                    pilot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
                    pilot.startUsingItem(InteractionHand.MAIN_HAND);
                }
            }
            case 21, 22, 23, 24 -> rescue(server.getLevel(Level.END));
            default -> throw new AssertionError("Unexpected skies phase " + phase);
        }
        phase++;
        return false;
    }

    private void rescue(ServerLevel level) throws ReflectiveOperationException {
        switch (phase) {
            case 21 -> {
                prepare(level);
                place(wing, level, FEET, 0);
                place(pilot, level, FEET.west(5), 0);
            }
            case 22 -> {
                for (var player : List.of(wing, pilot)) {
                    locked(player, END, ANCHOR);
                    defeat(player, "minecraft:ender_dragon", "alien/dragon");
                    purchase(player, END, ANCHOR, 1);
                }
                purchase(pilot, END, ANCHOR, 2);
            }
            case 23 -> {
                int bottom = level.getMinBuildHeight() - 7;
                place(wing, level, FEET.atY(bottom), 0);
                wing.setOnGround(false);
                wing.setDeltaMovement(0, -1, 0);
                wing.fallDistance = 12;
                boat = EntityType.CHEST_BOAT.create(level);
                boat.moveTo(Vec3.atBottomCenterOf(FEET.west(5)));
                boat.setItem(0, new ItemStack(Items.EMERALD, 7));
                check(level.addFreshEntity(boat) && pilot.startRiding(boat), "Board cargo boat");
                boat.moveTo(Vec3.atBottomCenterOf(FEET.west(5).atY(bottom)));
                boat.positionRider(pilot);
                boat.setOnGround(false);
                boat.setDeltaMovement(0, -1, 0);
                boat.fallDistance = 12;
            }
            case 24 -> {
                check(wing.blockPosition().equals(FEET) && RescueWindow.remaining(wing) > 0, "Rank I missed solo fall");
                check(boat.blockPosition().equals(FEET.west(5)) && pilot.getVehicle() == boat && RescueWindow.remaining(pilot) > 0,
                        "Rank II separated rider and cargo " + pilot.position() + " / " + boat.position());
                check(boat.getItem(0).is(Items.EMERALD) && boat.getItem(0).getCount() == 7, "Cargo changed");
                LogUtils.getLogger().info("PLAYTEST D03 solo rescue I and mounted chest boat with cargo II passed");
            }
        }
    }

    private void rank(ServerLevel level, int rank) throws Exception {
        proof(pilot, "heavenly/skyroot");
        for (var perk : List.of(CLOUD, WIND, DIVE)) {
            if (rank == 1) locked(wing, SKY, perk);
            if (perk != DIVE || rank == 1) purchase(pilot, SKY, perk, rank);
        }
        jump(level);
    }

    private void use(Id perk) throws ReflectiveOperationException {
        expectAction(pilot, perk.toString());
        press(pilot, perk.toString());
    }

    private void jump(ServerLevel level) throws Exception {
        fall(level, AIR);
        pilot.setSprinting(true);
        var jump = Class.forName("art.arcane.auram.compat.dimensions.DimensionHeavenly").getDeclaredMethod("jump", ServerPlayer.class);
        jump.setAccessible(true);
        if (phase == 2) {
            enabled(pilot, CLOUD, false);
            jump.invoke(null, pilot);
            check(pilot.fallDistance > 0 && !supported(pilot, AIR), "Disabled cloud caught fall");
            enabled(pilot, CLOUD, true);
            fall(level, AIR);
            pilot.setSprinting(true);
        }
        jump.invoke(null, pilot);
        check(pilot.fallDistance == 0 && supported(pilot, AIR), "Cloud missed fall");
    }

    private void startDive(ServerLevel level) {
        guard = husk(level, LEDGE.below(3).south(5));
        fall(level, LEDGE);
    }

    private void fall(ServerLevel level, BlockPos from) {
        pilot.stopFallFlying();
        place(pilot, level, from, 36);
        pilot.setOnGround(false);
        pilot.fallDistance = 3;
        pilot.setDeltaMovement(Vec3.ZERO);
    }

    private static void glide(ServerPlayer player, ServerLevel level, BlockPos pos) {
        place(player, level, pos, 0);
        player.setOnGround(false);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
        player.startFallFlying();
    }
}
