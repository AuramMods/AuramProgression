package art.arcane.auram.playtest;

import art.arcane.adapt.platform.value.Id;
import art.arcane.auramprogression.visibility.VisibilityFields;
import art.arcane.auramprogression.visibility.VisibilityShape;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.warden.SonicBoom;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static art.arcane.auram.playtest.DimensionIntegration.*;
import static art.arcane.auram.playtest.Playtest.*;

final class DimensionDepths {
    private static final Id NIGHT = Id.parse("auram:umbral");
    private static final Id SIGHT = Id.parse("auram:umbral/gloam_sight");
    private static final Id VEIL = Id.parse("auram:umbral/night_skin");
    private static final Id HUNT = Id.parse("auram:umbral/shadow_feed");
    private static final Id SOUL = Id.parse("auram:soul");
    private static final Id SOUND = Id.parse("auram:soul/quiet_soles");
    private static final Id BARRIER = Id.parse("auram:soul/sonic_ward");
    private static final Id MAP = Id.parse("auram:soul/soul_insulation");
    private static final BlockPos LAMP = FEET.south(3).above();
    private static final BlockPos TEMPLE = FEET.atY(84);
    private static final ResourceLocation MUSHROOM = ResourceLocation.parse("midnight:rockshroom");
    private final Readout readout = new Readout();
    private ServerPlayer guide;
    private ServerPlayer guest;
    private Mob watcher;
    private Mob quarry;
    private int phase;
    private int testedOff;
    private int next;
    private int[] outlines = {};
    private Vec3 scan;
    private byte[] ranges;
    private int ripples;
    private final List<Vec3> replay = new ArrayList<>();
    private int caught;
    private int audible;
    private Warden warden;
    private Vec3 stockImpulse;

    int phase() { return phase; }

    private void receive(Packet<?> packet) {
        readout.receive(packet);
        if (!(packet instanceof ClientboundCustomPayloadPacket payload) || !payload.getIdentifier().getPath().equals("dimension_platforms")) return;
        var buffer = payload.getData();
        try {
            int type = buffer.readVarInt();
            buffer.readResourceLocation();
            if (type == 2) outlines = buffer.readVarIntArray(12);
            if (type == 3) {
                scan = new Vec3(buffer.readVector3f());
                ranges = new byte[32];
                buffer.readBytes(ranges);
                ripples += buffer.readVarInt();
            }
        } finally {
            buffer.release();
        }
    }

    boolean tick(MinecraftServer server, int ticks) throws Exception {
        if (phase == 41) return true;
        if (ticks == 5) {
            guide = join(server, "Lantern", this::receive);
            guest = join(server, "Miner", packet -> {});
        }
        if (phase == 32) watcher.setDeltaMovement(0.2, 0, 0);
        if (ticks < 30 || ticks < next || profile(guide) == null || profile(guest) == null) return false;
        if (phase == 0 && !(enterOverworld(guide) & enterOverworld(guest))) return false;
        next = ticks + 10;
        if (phase != testedOff && disabledEffect()) {
            testedOff = phase;
            return false;
        }
        if (phase <= 19) midnight(server, ticks);
        else otherside(server, ticks);
        phase++;
        return false;
    }

    private boolean disabledEffect() throws ReflectiveOperationException {
        switch (phase) {
            case 3 -> {
                int count = guide.getMainHandItem().getCount();
                disabledPress(guide, VEIL);
                check(guide.getMainHandItem().getCount() == count && watcher.hasLineOfSight(guide), "Disabled paid shade");
            }
            case 16 -> {
                var before = guide.position();
                disabledPress(guide, HUNT);
                check(guide.position().equals(before) && guide.distanceToSqr(quarry) > 4, "Disabled lunge");
            }
            case 23 -> {
                disabledPress(guide, SOUND);
                guide.gameEvent(GameEvent.STEP);
                check(caught == 0, "Disabled step suppression");
            }
            case 24 -> {
                guide.forceAddEffect(new MobEffectInstance(MobEffects.DARKNESS, 300), null);
                disabledPress(guide, MAP);
                check(scan == null && audible == 0 && guide.hasEffect(MobEffects.DARKNESS), "Disabled echo scan");
            }
            default -> { return false; }
        }
        return true;
    }

    private void vibration(VanillaGameEvent event) {
        if (event.getLevel() != guide.level()) return;
        var type = event.getVanillaEvent();
        if (type == GameEvent.INSTRUMENT_PLAY && event.getCause() == guide) audible++;
        if (type != GameEvent.STEP && type != GameEvent.SPLASH && type != GameEvent.HIT_GROUND) return;
        if (event.isCanceled() && event.getCause() == guide) caught++;
        if (!event.isCanceled() && event.getCause() == null) replay.add(event.getEventPosition());
    }

    private void otherside(MinecraftServer server, int ticks) throws Exception {
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("deeperdarker:otherside")));
        switch (phase) {
            case 20 -> enter(level, TEMPLE);
            case 21 -> {
                for (var perk : List.of(SOUND, BARRIER, MAP)) locked(guide, SOUL, perk);
                structure(level, TEMPLE, "deeperdarker:ancient_temple");
                command(server, "execute in deeperdarker:otherside run fillbiome 80 80 80 91 91 91 deeperdarker:echoing_forest");
                var shard = ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("deeperdarker:reinforced_echo_shard"));
                guide.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(shard));
                guide.inventoryMenu.broadcastChanges();
                next = ticks + 30;
            }
            case 22 -> {
                for (String proof : List.of("temple", "echoing_forest", "reinforced_echo")) proof(guide, "soul/" + proof);
                for (var perk : List.of(SOUND, BARRIER, MAP)) {
                    locked(guest, SOUL, perk);
                    purchase(guide, SOUL, perk, 1);
                }
                MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, this::vibration);
            }
            case 23 -> {
                use(SOUND);
                guide.gameEvent(GameEvent.STEP);
                guide.gameEvent(GameEvent.STEP);
                check(caught == 1, "Did not suppress exactly one step");
            }
            case 24 -> {
                purchase(guide, SOUL, SOUND, 2);
                level.setBlockAndUpdate(TEMPLE.north(3).above(), Blocks.STONE.defaultBlockState());
                scanInDarkness();
            }
            case 25 -> {
                check(audible == 1 && scan != null && ranges[0] == 10 && ranges[16] == 48 && ripples == 0, "Audible echo rays: " + Arrays.toString(ranges));
                purchase(guide, SOUL, MAP, 2);
                use(SOUND);
                guide.gameEvent(GameEvent.SPLASH);
                check(caught == 2, "Splash leaked");
            }
            case 26 -> use(SOUND);
            case 27 -> {
                check(replay.size() == 1 && replay.get(0).distanceTo(guide.getEyePosition()) > 11, "Throw range " + replay);
                replay.clear();
                purchase(guide, SOUL, SOUND, 3);
                guide.setShiftKeyDown(true);
                next = ticks + 15;
            }
            case 28 -> {
                use(SOUND);
                guide.gameEvent(GameEvent.STEP);
                guide.setShiftKeyDown(false);
            }
            case 29 -> {
                place(guide, level, TEMPLE.east(), 0);
                guide.gameEvent(GameEvent.HIT_GROUND);
                check(caught == 4, "Crossing did not catch landing");
                use(SOUND);
                next = ticks + 3;
            }
            case 30 -> {
                check(replay.size() == 1, "Lost crossing timing");
                next = ticks + 10;
            }
            case 31 -> {
                check(replay.size() == 2 && replay.get(0).distanceTo(replay.get(1)) > 11, "Crossing replay " + replay);
                place(guide, level, TEMPLE, 0);
                scanInDarkness();
                watcher = husk(level, TEMPLE.east(3));
                watcher.setNoAi(false);
                watcher.setNoGravity(true);
                watcher.setDeltaMovement(0.2, 0, 0);
            }
            case 32 -> {
                check(audible == 2 && ripples > 0,
                        "Darkness scan: audible=" + audible + " ripples=" + ripples + " husk=" + watcher.position() + " oldX=" + watcher.xo);
                watcher.discard();
                purchase(guide, SOUL, MAP, 3);
                guide.setShiftKeyDown(true);
                next = ticks + 33;
            }
            case 33 -> level.playSound(null, TEMPLE.getX() + 3.5, TEMPLE.getY() + 1, TEMPLE.getZ() + 0.5,
                    SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1, 1);
            case 34 -> {
                scanInDarkness();
                guide.setShiftKeyDown(false);
            }
            case 35 -> {
                check(audible == 2 && scan.distanceToSqr(TEMPLE.getX() + 3.5, TEMPLE.getY() + 1, TEMPLE.getZ() + 0.5) < 0.01, "Silent map origin " + scan);
                level.removeBlock(TEMPLE.north(3).above(), false);
                guide.removeEffect(MobEffects.DARKNESS);
                guide.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
                place(guest, level, TEMPLE.north(2), 0);
                warden = EntityType.WARDEN.create(level);
                warden.setNoAi(true);
                warden.moveTo(Vec3.atBottomCenterOf(TEMPLE.south(8)));
                check(level.addFreshEntity(warden), "Warden spawn");
                watcher = husk(level, TEMPLE.east(3));
                guide.startUsingItem(InteractionHand.MAIN_HAND);
                next = ticks + 7;
            }
            case 36, 37, 38 -> {
                ServerPlayer victim = phase == 36 ? guide : guest;
                float health = victim.getHealth();
                var velocity = victim.getDeltaMovement();
                new Boom().fire(warden, victim);
                check(victim.getHealth() == health && victim.getDeltaMovement().equals(velocity), "Boom damage or impulse at " + phase);
                check((watcher.getDeltaMovement().x > 1) == (phase == 38), "Flank at " + phase);
                guide.stopUsingItem();
                if (phase != 38) {
                    purchase(guide, SOUL, BARRIER, phase - 34);
                    guide.startUsingItem(InteractionHand.MAIN_HAND);
                } else {
                    check(profile(guide).preferences().set(BARRIER, "enabled", "OFF"), "Disable barrier");
                    float healthBefore = guest.getHealth();
                    var before = guest.getDeltaMovement();
                    new Boom().fire(warden, guest);
                    stockImpulse = guest.getDeltaMovement().subtract(before);
                    check(guest.getHealth() < healthBefore, "Unguarded boom did not damage guest");
                    guest.setHealth(healthBefore);
                    place(guest, level, TEMPLE.north(2), 0);
                    next = ticks + 24;
                    return;
                }
                next = ticks + 7;
            }
            case 39 -> {
                guide.startUsingItem(InteractionHand.MAIN_HAND);
                next = ticks + 7;
            }
            case 40 -> {
                float health = guest.getHealth();
                var before = guest.getDeltaMovement();
                new Boom().fire(warden, guest);
                var impulse = guest.getDeltaMovement().subtract(before);
                LogUtils.getLogger().info("PLAYTEST D06 unguarded impulse {}, disabled impulse {}", stockImpulse, impulse);
                check(guest.getHealth() < health && stockImpulse.distanceToSqr(impulse) < .01,
                        "Disabled barrier: health " + health + " -> " + guest.getHealth() + ", motion " + before + " -> "
                                + guest.getDeltaMovement() + ", effects " + guest.getActiveEffects() + ", hurt timer " + guest.invulnerableTime);
                guide.stopUsingItem();
                watcher.discard();
                warden.discard();
                LogUtils.getLogger().info("PLAYTEST D06 forest, temple, shard, step, throw, crossing playback, Echo Map packets and Warden SonicBoom damage, push, flank, off passed");
            }
        }
    }

    private static final class Boom extends SonicBoom {
        void fire(Warden source, ServerPlayer victim) {
            var brain = source.getBrain();
            brain.setMemory(MemoryModuleType.ATTACK_TARGET, victim);
            brain.eraseMemory(MemoryModuleType.SONIC_BOOM_SOUND_DELAY);
            brain.eraseMemory(MemoryModuleType.SONIC_BOOM_SOUND_COOLDOWN);
            tick(victim.serverLevel(), source, victim.level().getGameTime());
            check(brain.hasMemoryValue(MemoryModuleType.SONIC_BOOM_SOUND_COOLDOWN), "No Warden attack");
        }
    }

    private void scanInDarkness() throws ReflectiveOperationException {
        guide.forceAddEffect(new MobEffectInstance(MobEffects.DARKNESS, 300), null);
        check(guide.hasEffect(MobEffects.DARKNESS), "Missing Darkness before Echo Map");
        use(MAP);
        check(guide.hasEffect(MobEffects.DARKNESS), "Echo Map cleared Darkness");
    }

    private void use(Id perk) throws ReflectiveOperationException {
        expectAction(guide, perk.toString());
        press(guide, perk.toString());
    }

    private void enter(ServerLevel level, BlockPos pos) throws Exception {
        prepare(level, pos);
        command(level.getServer(), "execute in " + level.dimension().location() + " run fillbiome 76 " + (pos.getY() - 4)
                + " 80 95 " + (pos.getY() + 7) + " 95 minecraft:plains");
        place(guide, level, pos, 0);
        place(guest, level, pos.west(6), 0);
    }

    private void midnight(MinecraftServer server, int ticks) throws Exception {
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("midnight:the_midnight")));
        switch (phase) {
            case 0 -> enter(level, FEET);
            case 1 -> {
                for (var perk : List.of(SIGHT, VEIL, HUNT)) locked(guide, NIGHT, perk);
                command(server, "execute in midnight:the_midnight run fillbiome 80 176 80 91 187 91 midnight:caverns");
                guide.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ForgeRegistries.ITEMS.getValue(MUSHROOM), 2));
                guide.inventoryMenu.broadcastChanges();
                defeat(guide, "midnight:hunter", "umbral/hunter");
                next = ticks + 30;
            }
            case 2 -> {
                proof(guide, "umbral/caverns");
                proof(guide, "umbral/rockshroom");
                for (var perk : List.of(SIGHT, VEIL, HUNT)) {
                    locked(guest, NIGHT, perk);
                    purchase(guide, NIGHT, perk, 1);
                }
                watcher = husk(level, FEET.south(10));
            }
            case 3 -> {
                check(Arrays.stream(outlines).anyMatch(id -> id == watcher.getId()), "No outline for watcher");
                check(watcher.hasLineOfSight(guide), "Sight before veil");
                int count = guide.getMainHandItem().getCount();
                use(VEIL);
                check(guide.getMainHandItem().getCount() == count - 1 && !watcher.hasLineOfSight(guide), "Paid private shade");
                place(guest, level, FEET.east(), 0);
                check(watcher.hasLineOfSight(guest), "Private shade leaked");
                purchase(guide, NIGHT, VEIL, 2);
                guide.setShiftKeyDown(true);
            }
            case 4, 5 -> place(guide, level, FEET.west((phase - 3) * 2), 0);
            case 6 -> {
                check(!watcher.hasLineOfSight(guide), "Crouched shade did not move");
                guide.setShiftKeyDown(false);
                purchase(guide, NIGHT, VEIL, 3);
                var plant = ForgeRegistries.BLOCKS.getValue(MUSHROOM).defaultBlockState();
                level.setBlock(FEET.west(3).south(3), plant, 2);
                level.setBlock(FEET.east(3).south(3), plant, 2);
                place(guide, level, FEET.west(3), 25);
            }
            case 7 -> {
                use(VEIL);
                readout.expect("Mark a second");
                place(guide, level, FEET.east(3), 25);
            }
            case 8 -> {
                use(VEIL);
                place(guest, level, FEET.south(3), 0);
                check(!watcher.hasLineOfSight(guest), "Crossing did not hide guest");
                level.removeBlock(FEET.east(3).south(3), false);
            }
            case 9 -> {
                check(watcher.hasLineOfSight(guest), "Broken crossing still hides guest");
                level.removeBlock(FEET.west(3).south(3), false);
                place(guest, level, FEET.west(6), 0);
                place(guide, level, FEET, 0);
                purchase(guide, NIGHT, SIGHT, 2);
                guide.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LANTERN));
            }
            case 10 -> {
                use(SIGHT);
                var lane = VisibilityFields.owned(guide, VisibilityShape.Kind.CLEAR);
                check(lane != null && !lane.shared() && lane.start().distanceToSqr(lane.end()) > 100, "No private lantern lane");
            }
            case 11 -> {
                use(SIGHT);
                check(VisibilityFields.owned(guide, VisibilityShape.Kind.CLEAR) == null, "Lane survived lowering");
                purchase(guide, NIGHT, SIGHT, 3);
                level.setBlockAndUpdate(LAMP.above(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(LAMP, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
                guide.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
            case 12 -> {
                use(SIGHT);
                var lane = VisibilityFields.owned(guide, VisibilityShape.Kind.CLEAR);
                check(lane != null && lane.shared() && lane.expires() == level.getGameTime() + 600, "Hanging lamp lane");
                level.removeBlock(LAMP, false);
                level.removeBlock(LAMP.above(), false);
            }
            case 13 -> {
                check(VisibilityFields.owned(guide, VisibilityShape.Kind.CLEAR) == null, "Stale lantern");
                var victim = husk(level, FEET.west(2));
                victim.hurt(guide.damageSources().playerAttack(guide), 1000);
                quarry = husk(level, FEET.south(5));
            }
            case 14 -> use(HUNT);
            case 15 -> {
                readout.expect(" at " + quarry.blockPosition().toShortString());
                purchase(guide, NIGHT, HUNT, 2);
            }
            case 16 -> {
                use(HUNT);
                check(guide.distanceToSqr(quarry) < 2, "Lunge missed");
                purchase(guide, NIGHT, HUNT, 3);
                quarry.hurt(guide.damageSources().playerAttack(guide), 1000);
                readout.expect("Shadow hunting");
            }
            case 17 -> readout.expect(" at " + watcher.blockPosition().toShortString());
            case 18 -> {
                use(HUNT);
                check(guide.distanceToSqr(watcher) < 2, "Second quarry");
                watcher.discard();
                check(profile(guide).preferences().set(SIGHT, "enabled", "OFF"), "Disable Gloam Sight");
                outlines = new int[0];
                watcher = husk(level, FEET.south(6));
            }
            case 19 -> {
                check(outlines.length == 0, "Disabled outlines");
                watcher.discard();
                LogUtils.getLogger().info("PLAYTEST D04 cavern, Rockshroom, Hunter, private outlines, lantern lanes, moving and joined shade, two-quarry hunt passed");
            }
        }
    }
}
