package art.arcane.auram.compat.dimensions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.Map;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.*;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;

public final class DimensionEffects {
    private static final Map<ServerPlayer, Anchor> ANCHORS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Integer> FIRE_RECOVERY = new WeakHashMap<>();
    private static final int DARK = 5;
    private static final String COOLDOWNS = "AuramDimensionCooldowns";

    private record Anchor(ResourceKey<Level> level, Vec3 position) {}

    private DimensionEffects() {}

    static void install() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOW, DimensionEffects::hurt);
        bus.addListener(EventPriority.LOWEST, DimensionEffects::damaged);
        bus.addListener(DimensionEffects::fall);
        bus.addListener(DimensionEffects::food);
        bus.addListener(EventPriority.LOWEST, DimensionEffects::mine);
        bus.addListener(DimensionEffects::pearl);
        bus.addListener(DimensionEffects::effect);
        bus.addListener(DimensionEffects::shield);
        bus.addListener(DimensionEffects::vibration);
        bus.addListener(DimensionEffects::kill);
        bus.addListener(DimensionEffects::tick);
        bus.addListener(DimensionEffects::dimensionChanged);
    }

    private static void hurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0F) return;
        var source = event.getSource();
        if (event.getEntity() instanceof ServerPlayer player) {
            if (source.is(DamageTypeTags.IS_FIRE) && absorbFire(player, event.getAmount())) {
                event.setCanceled(true);
                return;
            }
            if (source.is(DamageTypes.FELL_OUT_OF_WORLD) && returnToAnchor(player)) {
                event.setCanceled(true);
                return;
            }
            float damage = event.getAmount();
            if (source.is(DamageTypeTags.IS_EXPLOSION) && source.getEntity() instanceof Creeper) {
                damage = reduce(damage, benefit(player, BLAST_COVER));
            }
            if (source.is(DamageTypes.WITHER) || source.is(DamageTypes.WITHER_SKULL)) {
                damage = reduce(damage, benefit(player, WITHERING_RESOLVE));
            }
            if (source.is(DamageTypeTags.IS_PROJECTILE) && (player.fallDistance > 0F || player.isFallFlying())) {
                damage = reduce(damage, benefit(player, CROSSWIND));
            }
            if (source.is(DamageTypes.SONIC_BOOM)) damage = reduce(damage, benefit(player, SONIC_WARD));
            if (source.is(DamageTypeTags.IS_FREEZING)) damage = reduce(damage, benefit(player, WINTER_HIDE));
            if (hostile(source.getEntity())) {
                if (light(player) <= DARK) damage = reduce(damage, benefit(player, NIGHT_SKIN));
                if (source.getEntity() == source.getDirectEntity()
                        && player.level().getBiome(player.blockPosition()).value().getBaseTemperature() >= 1F) {
                    damage = reduce(damage, benefit(player, SUN_TEMPERED));
                }
            }
            event.setAmount(damage);
        } else if (source.getEntity() instanceof ServerPlayer attacker && hostile(event.getEntity())) {
            int bonus = light(attacker) <= DARK ? benefit(attacker, DUSK_HUNTER) : 0;
            if (source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == attacker) {
                if (event.getEntity().getMobType() == MobType.UNDEAD) bonus += benefit(attacker, ASHEN_EDGE);
                if (attacker.fallDistance > 0F && !attacker.onGround() && !attacker.onClimbable()) {
                    bonus += benefit(attacker, SKY_VANGUARD);
                }
            }
            if (bonus > 0) event.setAmount(event.getAmount() * (1F + bonus / 100F));
        }
    }

    private static boolean absorbFire(ServerPlayer player, float damage) {
        int rate = benefit(player, CINDER_STOMACH);
        if (rate <= 0 || player.hasEffect(MobEffects.FIRE_RESISTANCE)) return false;
        float cost = damage * rate / 100F;
        var food = player.getFoodData();
        if (food.getSaturationLevel() <= 0F) return false;
        food.setSaturation(Math.max(0F, food.getSaturationLevel() - cost));
        clearFire(player);
        FIRE_RECOVERY.put(player, player.tickCount + 10);
        return true;
    }

    private static void clearFire(ServerPlayer player) {
        player.clearFire();
        player.setSharedFlagOnFire(false);
    }

    private static void damaged(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !hostile(event.getSource().getEntity())) return;
        float remaining = player.getHealth() - event.getAmount();
        if (event.getAmount() <= 0F || remaining <= 0F || remaining >= player.getMaxHealth() * 0.4F) return;
        int cooldown = benefit(player, TWILIGHT_RECOVERY);
        if (cooldown > 0 && useCooldown(player, "twilight_recovery", cooldown)) player.heal(4F);
    }

    private static void fall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            int blocks = benefit(player, CLOUDSTEP);
            if (blocks > 0) event.setDistance(Math.max(0F, event.getDistance() - blocks));
        }
    }

    private static void food(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var food = event.getItem().getFoodProperties(player);
        if (food == null || food.getNutrition() <= 0) return;
        int extra = benefit(player, TRAIL_RATIONS);
        var hunger = player.getFoodData();
        if (extra > 0) hunger.setSaturation(Math.min(hunger.getFoodLevel(), hunger.getSaturationLevel() + extra));
    }

    private static void mine(BlockEvent.BreakEvent event) {
        int xp = event.getExpToDrop();
        if (xp <= 0 || !(event.getPlayer() instanceof ServerPlayer player)) return;
        var block = event.getState();
        if (block.is(BlockTags.MINEABLE_WITH_PICKAXE)
                && (block.is(BlockTags.COAL_ORES)
                || block.is(BlockTags.IRON_ORES) || block.is(BlockTags.COPPER_ORES) || block.is(BlockTags.GOLD_ORES)
                || block.is(BlockTags.REDSTONE_ORES) || block.is(BlockTags.LAPIS_ORES)
                || block.is(BlockTags.DIAMOND_ORES) || block.is(BlockTags.EMERALD_ORES))
                && !block.is(Tags.Blocks.ORES_IN_GROUND_NETHERRACK)) {
            int percent = benefit(player, DEEP_DELVER);
            if (percent > 0) {
                long scaled = (long) xp * percent;
                long extra = scaled / 100 + (player.getRandom().nextInt(100) < scaled % 100 ? 1 : 0);
                event.setExpToDrop((int) Math.min(Integer.MAX_VALUE, xp + extra));
            }
        }
    }

    private static void pearl(EntityTeleportEvent.EnderPearl event) {
        int percent = benefit(event.getPlayer(), PEARL_SKIN);
        if (percent > 0) event.setAttackDamage(reduce(event.getAttackDamage(), percent));
    }

    private static void effect(MobEffectEvent.Applicable event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getResult() == Event.Result.DENY) return;
        var effect = event.getEffectInstance().getEffect();
        if ((effect == MobEffects.LEVITATION && roll(player, STILL_AIR))
                || ((effect == MobEffects.DARKNESS || effect == MobEffects.BLINDNESS) && roll(player, SOUL_INSULATION))) {
            event.setResult(Event.Result.DENY);
        }
    }

    private static void shield(ShieldBlockEvent event) {
        if (event.shieldTakesDamage() && event.getEntity() instanceof ServerPlayer player && roll(player, PHARAOHS_GUARD)) {
            event.setShieldTakesDamage(false);
        }
    }

    private static void vibration(VanillaGameEvent event) {
        var sound = event.getVanillaEvent();
        if ((sound == GameEvent.STEP || sound == GameEvent.SWIM || sound == GameEvent.HIT_GROUND)
                && event.getCause() instanceof ServerPlayer player && roll(player, QUIET_SOLES)) {
            event.setCanceled(true);
        }
    }

    private static void kill(LivingDeathEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer player && hostile(event.getEntity())
                && light(player) <= DARK && player.getHealth() < player.getMaxHealth()) {
            int healing = benefit(player, SHADOW_FEED);
            if (healing > 0 && useCooldown(player, "shadow_feed", 3)) player.heal(healing);
        }
    }

    private static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || !player.isAlive()) return;
        if (player.getRemainingFireTicks() > 0) {
            if (FIRE_RECOVERY.getOrDefault(player, 0) > player.tickCount && benefit(player, CINDER_STOMACH) > 0) {
                clearFire(player);
            } else if (!player.isInLava()) absorbFire(player, 1F);
        }
        if (player.tickCount % 10 != 0) return;
        if (player.onGround() && !player.isPassenger() && !player.isInWater() && !player.isInLava()
                && benefit(player, VOID_ANCHOR) > 0 && safe(player, player.position())) {
            ANCHORS.put(player, new Anchor(player.level().dimension(), player.position()));
        }
        if (player.tickCount % 20 == 0) {
            int threshold = benefit(player, GLOAM_SIGHT);
            if (threshold > 0 && light(player) <= threshold) {
                var current = player.getEffect(MobEffects.NIGHT_VISION);
                if (current == null || (!current.isInfiniteDuration() && current.getDuration() < 260)) {
                    player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 280, 0, true, false, false));
                }
            }
        }
    }

    private static void dimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) ANCHORS.remove(player);
    }

    private static boolean returnToAnchor(ServerPlayer player) {
        Anchor anchor = ANCHORS.get(player);
        int cooldown = benefit(player, VOID_ANCHOR);
        if (cooldown <= 0 || anchor == null || !anchor.level().equals(player.level().dimension())
                || !safe(player, anchor.position()) || !useCooldown(player, "void_anchor", cooldown)) return false;
        player.teleportTo(anchor.position().x, anchor.position().y, anchor.position().z);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        return true;
    }

    private static boolean safe(ServerPlayer player, Vec3 target) {
        var level = player.serverLevel();
        var feet = BlockPos.containing(target);
        var floor = feet.below();
        if (!level.hasChunkAt(feet) || !level.getWorldBorder().isWithinBounds(feet)) return false;
        var ground = level.getBlockState(floor);
        return level.getFluidState(feet).isEmpty() && !level.getBlockState(feet).is(BlockTags.FIRE)
                && !ground.is(Blocks.MAGMA_BLOCK) && !(ground.getBlock() instanceof CampfireBlock)
                && ground.isFaceSturdy(level, floor, Direction.UP)
                && level.noCollision(player, player.getBoundingBox().move(target.subtract(player.position())));
    }

    private static boolean useCooldown(ServerPlayer player, String key, int seconds) {
        CompoundTag data = player.getPersistentData();
        CompoundTag persistent = data.getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag cooldowns = persistent.getCompound(COOLDOWNS);
        long now = player.server.overworld().getGameTime();
        if (now < cooldowns.getLong(key)) return false;
        cooldowns.putLong(key, now + seconds * 20L);
        persistent.put(COOLDOWNS, cooldowns);
        data.put(Player.PERSISTED_NBT_TAG, persistent);
        return true;
    }

    public static float retainHunger(Player player, float exhaustion) {
        return player instanceof ServerPlayer serverPlayer && exhaustion > 0F
                ? reduce(exhaustion, benefit(serverPlayer, CARAVAN_RATIONS)) : exhaustion;
    }

    private static boolean hostile(net.minecraft.world.entity.Entity entity) {
        return entity != null && entity.getType().getCategory() == MobCategory.MONSTER;
    }

    private static int light(ServerPlayer player) {
        return player.level().getMaxLocalRawBrightness(player.blockPosition());
    }

    private static boolean roll(ServerPlayer player, DimensionAdaptations.Perk perk) {
        int percent = benefit(player, perk);
        return percent > 0 && (percent == 100 || player.getRandom().nextInt(100) < percent);
    }

    private static float reduce(float amount, int percent) {
        return amount * (1F - percent / 100F);
    }
}
