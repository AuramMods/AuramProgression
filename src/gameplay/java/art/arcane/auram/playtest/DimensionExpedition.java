package art.arcane.auram.playtest;

import art.arcane.adapt.platform.value.Id;
import art.arcane.auramprogression.RescueWindow;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static art.arcane.auram.playtest.DimensionIntegration.*;
import static art.arcane.auram.playtest.Playtest.*;

final class DimensionExpedition {
    private static final Id NETHER = Id.parse("auram:hellscape");
    private static final Id EARTH = Id.parse("auram:earthling");
    private static final Id STORM = Id.parse("auram:earthling/trail_rations");
    private static final BlockPos ROD = FEET.south(9).above();
    private final Readout warning = new Readout();
    private final Readout guest = new Readout();
    private LightningBolt bolt;
    private static final Id FIRE = Id.parse("auram:hellscape/cinder_stomach");
    private static final Id ASH = Id.parse("auram:hellscape/ashen_edge");
    private static final Id CROWN = Id.parse("auram:hellscape/withering_resolve");
    private static final Id END = Id.parse("auram:alien");
    private static final Id BRAKE = Id.parse("auram:alien/pearl_skin");
    private static final Id PILOT = Id.parse("auram:alien/still_air");
    private static final Id ANCHOR = Id.parse("auram:alien/void_anchor");
    private static final BlockPos STOVE = FEET.south(3).above();
    private static final BlockPos POOL = FEET.south(5);
    private ServerPlayer traveler;
    private ServerPlayer partner;
    private Mob attacker;
    private WitherSkull skull;
    private ThrownEnderpearl pearl;
    private Vec3 suspended;
    private int phase;
    private int next;
    private int storedLift;
    private int testedOff;

    int phase() { return phase; }

    boolean tick(MinecraftServer server, int ticks) throws Exception {
        if (phase == 40) return true;
        if (ticks == 5) {
            traveler = join(server, "Wayfinder", warning::receive);
            partner = join(server, "Passenger", guest::receive);
        }
        if (ticks < 30 || ticks < next || profile(traveler) == null || profile(partner) == null) return false;
        if (phase == 0 && !(enterOverworld(traveler) & enterOverworld(partner))) return false;
        next = ticks + 10;
        if (testedOff != phase && disabledEffect()) {
            testedOff = phase;
            return false;
        }
        if (phase == 31 && traveler.getY() < traveler.level().getMinBuildHeight()) {
            check(traveler.getY() <= traveler.level().getMinBuildHeight() - 6 && RescueWindow.remaining(traveler) == 0, "Disabled rescue");
            enabled(traveler, ANCHOR, true);
            place(traveler, traveler.serverLevel(), FEET, 0);
            return false;
        }
        if (phase <= 17) nether(server, ticks);
        else if (phase <= 33) end(server, ticks);
        else weather(server.overworld(), ticks);
        phase++;
        return false;
    }

    private boolean disabledEffect() throws Exception {
        switch (phase) {
            case 3 -> {
                enabled(traveler, FIRE, false);
                enabled(traveler, CROWN, false);
                traveler.getFoodData().setSaturation(2);
                float before = traveler.getHealth();
                traveler.setSecondsOnFire(5);
                traveler.hurt(traveler.damageSources().inFire(), 2);
                check(traveler.isOnFire() && traveler.getHealth() < before && traveler.getFoodData().getSaturationLevel() == 2,
                        "Disabled fire catch");
                traveler.clearFire();
                traveler.addEffect(new MobEffectInstance(MobEffects.WITHER, 200));
                next += 11;
            }
            case 9 -> {
                disabledPress(traveler, ASH);
                check(traveler.getDeltaMovement().y < 0.1, "Disabled magma leap");
            }
            case 20 -> {
                disabledPress(traveler, BRAKE);
                check(pearl.isAlive() && traveler.getInventory().countItem(Items.ENDER_PEARL) == 2, "Disabled pearl refund");
            }
            case 29 -> {
                disabledPress(traveler, PILOT);
                check(traveler.hasEffect(MobEffects.LEVITATION) && traveler.getMainHandItem().getTagElement("auram:stored_lift") == null,
                        "Disabled lift capture");
            }
            case 31 -> {
                enabled(traveler, ANCHOR, false);
                var level = traveler.serverLevel();
                place(traveler, level, FEET.atY(level.getMinBuildHeight() - 6), 0);
                traveler.setOnGround(false);
                traveler.setDeltaMovement(0, -1, 0);
                traveler.fallDistance = 12;
            }
            default -> { return false; }
        }
        return true;
    }

    private void travel(ServerLevel level) {
        prepare(level);
        place(traveler, level, FEET, 0);
        place(partner, level, FEET.east(5), 0);
    }

    private void use(Id perk) throws ReflectiveOperationException {
        expectAction(traveler, perk.toString());
        press(traveler, perk.toString());
    }

    private void catchFire() {
        var food = traveler.getFoodData();
        food.setSaturation(2);
        float health = traveler.getHealth();
        traveler.setSecondsOnFire(5);
        traveler.hurt(traveler.damageSources().inFire(), 2);
        check(!traveler.isOnFire() && traveler.getHealth() == health && food.getSaturationLevel() == 1, "Fire catch at phase " + phase);
    }

    private void nether(MinecraftServer server, int ticks) throws Exception {
        var level = server.getLevel(Level.NETHER);
        switch (phase) {
            case 0 -> {
                var team = server.getScoreboard().addPlayerTeam("Expedition");
                server.getScoreboard().addPlayerToTeam(traveler.getScoreboardName(), team);
                server.getScoreboard().addPlayerToTeam(partner.getScoreboardName(), team);
                travel(level);
                next = ticks + 55;
            }
            case 1 -> {
                for (var perk : List.of(FIRE, ASH, CROWN)) locked(traveler, NETHER, perk);
                defeat(traveler, "minecraft:blaze", "hellscape/blaze");
                defeat(traveler, "minecraft:wither_skeleton", "hellscape/wither_skeleton");
                traveler.getInventory().add(new ItemStack(Items.ANCIENT_DEBRIS));
                traveler.inventoryMenu.broadcastChanges();
            }
            case 2 -> {
                proof(traveler, "hellscape/ancient_debris");
                for (var perk : List.of(FIRE, ASH, CROWN)) {
                    locked(partner, NETHER, perk);
                    purchase(traveler, NETHER, perk, 1);
                }
                traveler.getFoodData().setSaturation(0);
                float health = traveler.getHealth();
                int immunity = traveler.invulnerableTime;
                boolean hurt = traveler.hurt(traveler.damageSources().inFire(), 2);
                check(traveler.getHealth() < health, "Free fire protection at zero saturation: " + health + " -> "
                        + traveler.getHealth() + ", hit " + hurt + ", immunity " + immunity + ", transfer "
                        + traveler.isChangingDimension() + ", effects " + traveler.getActiveEffects());
                next = ticks + 21;
            }
            case 3 -> {
                check(traveler.hasEffect(MobEffects.WITHER), "Disabled Crown caught Wither");
                traveler.removeEffect(MobEffects.WITHER);
                enabled(traveler, CROWN, true);
                enabled(traveler, FIRE, true);
                catchFire();
                traveler.addEffect(new MobEffectInstance(MobEffects.WITHER, 200));
                next = ticks + 61;
            }
            case 4 -> {
                check(!traveler.hasEffect(MobEffects.WITHER), "Wither was not caught");
                purchase(traveler, NETHER, FIRE, 2);
                catchFire();
                attacker = husk(level, FEET.south(4));
            }
            case 5 -> {
                use(FIRE);
                check(attacker.isOnFire(), "Fire breath missed husk");
                attacker.discard();
                purchase(traveler, NETHER, FIRE, 3);
                level.setBlockAndUpdate(STOVE, Blocks.FURNACE.defaultBlockState());
                next = ticks + 61;
            }
            case 6 -> catchFire();
            case 7 -> {
                use(FIRE);
                check(!level.getBlockState(STOVE).getValue(AbstractFurnaceBlock.LIT), "Empty furnace accepted heat");
                var furnace = (AbstractFurnaceBlockEntity) level.getBlockEntity(STOVE);
                furnace.setItem(0, new ItemStack(Items.RAW_IRON));
            }
            case 8 -> {
                use(FIRE);
                check(level.getBlockState(STOVE).getValue(AbstractFurnaceBlock.LIT), "Rejected use lost stored heat");
                purchase(traveler, NETHER, CROWN, 2);
                traveler.setShiftKeyDown(true);
                level.setBlockAndUpdate(FEET.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
                next = ticks + 65;
            }
            case 9 -> {
                use(ASH);
                check(traveler.getDeltaMovement().y > 0.7, "Rank I magma leap");
                place(traveler, level, FEET, 0);
                level.setBlockAndUpdate(FEET.below(), Blocks.STONE.defaultBlockState());
                traveler.setShiftKeyDown(false);
                traveler.addEffect(new MobEffectInstance(MobEffects.WITHER, 200));
                attacker = husk(level, FEET.south(2));
            }
            case 10 -> {
                attacker.hurt(traveler.damageSources().playerAttack(traveler), 1);
                check(attacker.hasEffect(MobEffects.WITHER) && !traveler.hasEffect(MobEffects.WITHER), "Wither transfer");
                attacker.discard();
                purchase(traveler, NETHER, CROWN, 3);
                purchase(traveler, NETHER, ASH, 2);
                next = ticks + 201;
            }
            case 11 -> {
                var furnace = (AbstractFurnaceBlockEntity) level.getBlockEntity(STOVE);
                check(furnace.getItem(2).is(Items.IRON_INGOT) && furnace.getItem(1).isEmpty(), "Heat failed to smelt iron");
                level.removeBlock(STOVE, false);
                attacker = husk(level, FEET.south(5));
                traveler.addEffect(new MobEffectInstance(MobEffects.WITHER, 200));
                skull = EntityType.WITHER_SKULL.create(level);
                skull.setOwner(attacker);
                skull.setPos(traveler.getEyePosition().add(0, 0, 4));
                skull.setDeltaMovement(0, 0, -0.08);
                check(level.addFreshEntity(skull), "Wither skull spawn");
            }
            case 12 -> {
                use(CROWN);
                check(skull.isRemoved() && attacker.hasEffect(MobEffects.WEAKNESS), "Skull shatter and stun");
                attacker.discard();
                level.setBlockAndUpdate(FEET.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
                for (var pos : BlockPos.betweenClosed(POOL.below().north(2), POOL.below().south(4))) {
                    level.setBlockAndUpdate(pos, Blocks.LAVA.defaultBlockState());
                }
                traveler.setShiftKeyDown(true);
            }
            case 13, 15 -> {
                use(ASH);
                var leap = traveler.getDeltaMovement();
                check(leap.z > 1 && leap.y > 0.7, "Magma kick");
                place(traveler, level, POOL, 0);
                traveler.setShiftKeyDown(false);
                traveler.setSprinting(phase == 15);
                traveler.setDeltaMovement(0, -0.08, 0);
                next = ticks + 2;
            }
            case 14 -> {
                check(supported(traveler, POOL) && !supported(partner, POOL.south()), "Private crust collision");
                purchase(traveler, NETHER, ASH, 3);
                place(partner, level, FEET.east(5), 0);
                place(traveler, level, FEET, 0);
                traveler.setShiftKeyDown(true);
                next = ticks + 162;
            }
            case 16 -> {
                place(traveler, level, POOL.south(2), 0);
                traveler.setSprinting(true);
                traveler.setDeltaMovement(0, -0.08, 0);
            }
            case 17 -> {
                check(supported(partner, POOL.south(3)) && level.getBlockState(POOL.below()).is(Blocks.LAVA), "Shared crust path");
                traveler.setSprinting(false);
                LogUtils.getLogger().info("PLAYTEST D05 proofs, saturation, breath, empty and working furnaces, transfer, skull, leap and private/shared lava collision passed");
                travel(server.getLevel(Level.END));
            }
        }
    }

    static boolean supported(ServerPlayer player, BlockPos above) {
        place(player, player.serverLevel(), above, 0);
        player.move(MoverType.SELF, new Vec3(0, -0.25, 0));
        return player.getY() == above.getY();
    }

    private void weather(ServerLevel level, int ticks) throws Exception {
        switch (phase) {
            case 34 -> {
                travel(level);
                place(partner, level, FEET.west(6), 0);
                locked(traveler, EARTH, STORM);
                structure(level, FEET, "minecraft:village_plains");
                level.setBlockAndUpdate(FEET.east(2).above(3), Blocks.STONE.defaultBlockState());
                next = ticks + 25;
            }
            case 35, 36, 37 -> {
                if (phase == 35) {
                    proof(traveler, "earthling/village");
                    locked(partner, EARTH, STORM);
                }
                if (bolt != null) check(bolt.isAddedToWorld() || bolt.isRemoved(), "Delayed bolt lost");
                purchase(traveler, EARTH, STORM, phase - 34);
                warning.messages.clear();
                if (phase == 35) {
                    enabled(traveler, STORM, false);
                    var immediate = EntityType.LIGHTNING_BOLT.create(level);
                    immediate.moveTo(Vec3.atBottomCenterOf(FEET.south(12).west(6)));
                    check(level.addFreshEntity(immediate) && warning.messages.stream().noneMatch(text -> text.startsWith("Lightning in")),
                            "Disabled lightning warning or delay");
                    immediate.discard();
                    enabled(traveler, STORM, true);
                }
                bolt = EntityType.LIGHTNING_BOLT.create(level);
                bolt.moveTo(Vec3.atBottomCenterOf(FEET.south(12).west(6)));
                check(!level.addFreshEntity(bolt), "Lightning struck before warning");
                check(guest.messages.stream().noneMatch(text -> text.startsWith("Lightning in")), "Warning leaked");
                check(warning.messages.stream().anyMatch(text -> text.startsWith("Lightning in 3s")
                        && text.contains("Roof:") == (phase >= 36)), "Storm warning: " + warning.messages);
                if (phase == 37) {
                    level.setBlockAndUpdate(ROD, Blocks.LIGHTNING_ROD.defaultBlockState());
                } else next = ticks + 65;
            }
            case 38 -> {
                use(STORM);
                warning.expect("Grounding strike");
                next = ticks + 52;
            }
            case 39 -> {
                check(bolt.blockPosition().equals(ROD.above()), "Strike missed rod");
                LogUtils.getLogger().info("PLAYTEST D07 village location, private lightning warning, roof and actual redirected strike passed");
            }
        }
    }

    private void throwPearl(ServerLevel level) {
        var hand = InteractionHand.MAIN_HAND;
        traveler.setXRot(-30);
        traveler.setShiftKeyDown(false);
        var result = traveler.gameMode.useItem(traveler, level, traveler.getMainHandItem(), hand);
        check(result.consumesAction(), "Throw pearl");
        var flying = level.getEntitiesOfClass(ThrownEnderpearl.class, traveler.getBoundingBox().inflate(3));
        check(flying.size() == 1, "Pearl spawn");
        pearl = flying.get(0);
    }

    private void end(MinecraftServer server, int ticks) throws Exception {
        var level = server.getLevel(Level.END);
        switch (phase) {
            case 18 -> {
                for (var perk : List.of(BRAKE, PILOT, ANCHOR)) locked(traveler, END, perk);
                defeat(traveler, "minecraft:enderman", "alien/enderman");
                defeat(traveler, "minecraft:shulker", "alien/shulker");
                defeat(traveler, "minecraft:ender_dragon", "alien/dragon");
                for (var perk : List.of(BRAKE, PILOT, ANCHOR)) {
                    locked(partner, END, perk);
                    purchase(traveler, END, perk, 1);
                }
                next = ticks + 25;
            }
            case 19 -> {
                traveler.getInventory().clearOrCountMatchingItems(stack -> stack.is(Items.ENDER_PEARL), -1, traveler.inventoryMenu.getCraftSlots());
                traveler.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.ENDER_PEARL, 3));
                throwPearl(level);
            }
            case 20 -> {
                check(traveler.getInventory().countItem(Items.ENDER_PEARL) == 2, "Pearl was not paid");
                use(BRAKE);
                check(pearl.isRemoved() && traveler.getInventory().countItem(Items.ENDER_PEARL) == 3, "Recall");
                purchase(traveler, END, BRAKE, 2);
                next = ticks + 15;
            }
            case 21 -> throwPearl(level);
            case 22 -> {
                traveler.setShiftKeyDown(true);
                use(BRAKE);
                suspended = pearl.position();
            }
            case 23 -> {
                check(pearl.isAlive() && suspended.distanceToSqr(pearl.position()) < 0.01, "Suspended pearl drifted");
                use(BRAKE);
            }
            case 24 -> {
                check(pearl.distanceToSqr(suspended) > 20, "Suspended pearl failed to resume");
                use(BRAKE);
                purchase(traveler, END, BRAKE, 3);
            }
            case 25 -> {
                traveler.setXRot(-80);
                use(BRAKE);
                place(traveler, level, FEET.atY(100), 0);
                pearl.setPos(FEET.getX(), level.getMinBuildHeight() + 2, FEET.getZ());
                traveler.setShiftKeyDown(false);
            }
            case 26 -> {
                check(pearl.isRemoved() && traveler.getInventory().countItem(Items.ENDER_PEARL) == 3, "Unsafe pearl lost");
                place(traveler, level, FEET, 0);
                traveler.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 200));
            }
            case 27 -> {
                traveler.setShiftKeyDown(true);
                use(PILOT);
                check(traveler.getDeltaMovement().z > 0.5 && traveler.getDeltaMovement().y < 0, "Levitation steering");
                traveler.setShiftKeyDown(false);
                purchase(traveler, END, PILOT, 2);
            }
            case 28 -> {
                traveler.setXRot(80);
                use(PILOT);
                check(!traveler.hasEffect(MobEffects.LEVITATION) && traveler.getDeltaMovement().y < -0.8, "Dive");
                purchase(traveler, END, PILOT, 3);
                traveler.setXRot(0);
                traveler.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHULKER_SHELL));
                traveler.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 120));
            }
            case 29 -> {
                storedLift = traveler.getEffect(MobEffects.LEVITATION).getDuration();
                use(PILOT);
                check(storedLift > 0 && !traveler.hasEffect(MobEffects.LEVITATION)
                        && traveler.getMainHandItem().getTagElement("auram:stored_lift") != null, "Could not store lift");
            }
            case 30 -> {
                use(PILOT);
                var released = traveler.getEffect(MobEffects.LEVITATION);
                check(released != null && released.getDuration() == storedLift
                                && traveler.getMainHandItem().getTagElement("auram:stored_lift") == null,
                        "Stored lift changed: " + storedLift + " -> " + released + ", " + traveler.getMainHandItem().getTag());
                traveler.removeEffect(MobEffects.LEVITATION);
                traveler.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
                check(command(partner, "voidanchor follow Wayfinder") == 0, "Shared early");
                purchase(traveler, END, ANCHOR, 2);
                purchase(traveler, END, ANCHOR, 3);
                place(traveler, level, FEET, 0);
            }
            case 31 -> {
                check(RescueWindow.remaining(traveler) == 0, "Disabled rescue spent cooldown");
                check(command(partner, "voidanchor follow Wayfinder") == 1, "Rescue opt-in");
                place(traveler, level, FEET.atY(level.getMinBuildHeight() - 3), 0);
                traveler.setOnGround(false);
                traveler.setDeltaMovement(0, -1, 0);
                next = ticks + 1;
            }
            case 32 -> {
                check(RescueWindow.remaining(traveler) == 0, "Rescue spent too early");
                for (var player : List.of(partner, traveler)) {
                    place(player, level, FEET.atY(level.getMinBuildHeight() - 6), 0);
                    player.setOnGround(false);
                    player.setDeltaMovement(0, -1, 0);
                    player.fallDistance = 12;
                }
                next = ticks + 2;
            }
            case 33 -> {
                for (var player : List.of(partner, traveler)) {
                    check(player.getY() == FEET.getY() && RescueWindow.remaining(player) > 0,
                            "Void rescue missed " + player.getScoreboardName() + " at " + player.position());
                    check(!RescueWindow.tryRescue(player, () -> true), "Double rescue");
                }
                check(traveler.getMainHandItem().is(Items.TOTEM_OF_UNDYING), "Void rescue consumed totem");
                LogUtils.getLogger().info("PLAYTEST D03 End kills, paid pearl return/hold/release/safety, levitation steering/dive/shell and consenting shared void rescue passed");
            }
        }
    }
}
