package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.SCARAB_GUARD;

final class DimensionScarabGuard {
    private static final Map<ServerPlayer, DimensionScarabGuard> GUARDS = new WeakHashMap<>();
    private static final int COOLDOWN = 8;
    static final int RANGE = 16;
    static final int DOUBLE_TICKS = 80;
    private final Mob attacker;
    private final SandDouble decoy;
    private final Parry parry;
    private DimensionScarabSwarm swarm;

    record Parry(int rank, UUID attacker, long expires) {
        static Parry block(int rank, UUID attacker, int ticks, float damage, long now) {
            if (rank <= 0 || ticks < 5 || ticks >= 11 || !(damage > 0)) return null;
            return new Parry(rank, attacker, now + DOUBLE_TICKS);
        }

        boolean draws(UUID source, long now, int currentRank) {
            return rank >= 2 && currentRank >= 2 && now < expires && attacker.equals(source);
        }

        boolean releases(long now, int currentRank) {
            return rank == 3 && currentRank == 3 && now < expires;
        }
    }

    private DimensionScarabGuard(Mob attacker, SandDouble decoy, Parry parry) {
        this.attacker = attacker;
        this.decoy = decoy;
        this.parry = parry;
    }

    static void addStats(int level, StatLines lines) {
        lines.addLore("I: " + SCARAB_GUARD.stat);
        if (level >= 2) lines.addLore("II: Leave a sand double for 4 seconds. It draws the attacker's next hit.");
        if (level >= 3) {
            lines.addLore("III: The broken double releases scarabs. They fly around cover and strike for 6 damage.");
            lines.addLore("Use the double to break it early. Scarabs chase for up to 4 seconds.");
        }
        lines.addLore("Unlock: " + SCARAB_GUARD.description);
        lines.addLore("Raise a shield 5 to 10 ticks before impact. Stay within 16 blocks of the attacker.");
        lines.addLore("Ordinary monsters only. Normal shield wear. " + COOLDOWN + "-second cooldown. Turn off in Adapt.");
    }

    static void shield(ShieldBlockEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isBlocking()
                || !(event.getDamageSource().getEntity() instanceof Mob attacker)) return;
        int rank = DimensionAdaptations.benefit(player, SCARAB_GUARD);
        var level = player.serverLevel();
        long now = level.getGameTime();
        var parry = Parry.block(rank, attacker.getUUID(), player.getTicksUsingItem(), event.getBlockedDamage(), now);
        if (parry == null || !valid(player, attacker)
                || !VisibilityFields.loaded(level, new AABB(player.getEyePosition(), attacker.getEyePosition()))
                || !player.hasLineOfSight(attacker) || !DimensionEffects.useCooldown(player, "scarab_guard", COOLDOWN)) return;
        stop(player);
        DimensionSight.of(player).blind(attacker.getUUID(), now);
        player.displayClientMessage(Component.literal("Scarab Guard · Blinded for 2s · Ready in " + COOLDOWN + "s"), true);
        burst(level, attacker.getEyePosition(), 24);
        level.playSound(null, player.blockPosition(), SoundEvents.SAND_BREAK, SoundSource.PLAYERS, 1F, 0.8F);
        if (rank < 2) return;
        var decoy = new SandDouble(player);
        if (!VisibilityFields.loaded(level, decoy.getBoundingBox()) || !level.noCollision(decoy, decoy.getBoundingBox())
                || !level.addFreshEntity(decoy)) return;
        var guard = new DimensionScarabGuard(attacker, decoy, parry);
        GUARDS.put(player, guard);
        guard.lure(player);
    }

    static boolean valid(ServerPlayer player, Mob attacker) {
        return attacker.distanceToSqr(player) <= RANGE * RANGE && DimensionPower.hostile(player, SCARAB_GUARD, attacker)
                && DimensionPower.permits(player, SCARAB_GUARD, player.position());
    }

    private void lure(ServerPlayer player) {
        if (attacker.getTarget() == null || attacker.getTarget() == player) attacker.setTarget(decoy);
        var brain = attacker.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == player) {
            brain.setMemory(MemoryModuleType.ATTACK_TARGET, decoy);
        }
    }

    static void intercept(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0) return;
        var guard = GUARDS.get(player);
        if (guard == null || guard.swarm != null || event.getSource().getEntity() != guard.attacker
                || event.getSource().is(DamageTypeTags.BYPASSES_SHIELD) || event.getSource().is(DamageTypeTags.IS_EXPLOSION)
                || guard.decoy.distanceToSqr(player) > 4 || !player.hasLineOfSight(guard.decoy)) return;
        if (guard.decoy.hurt(event.getSource(), event.getAmount())) event.setCanceled(true);
    }

    static void tick(ServerPlayer player) {
        var guard = GUARDS.get(player);
        if (guard == null) return;
        int rank = DimensionAdaptations.benefit(player, SCARAB_GUARD);
        if (rank < 2 || !valid(player, guard.attacker)) {
            stop(player);
        } else if (guard.swarm != null) {
            if (rank < 3 || !guard.swarm.chase(player, guard.attacker)) stop(player);
        } else if (player.level().getGameTime() >= guard.parry.expires || !guard.intact(player)) {
            stop(player);
        } else {
            guard.lure(player);
            if (player.tickCount % 5 == 0) burst(player.serverLevel(), guard.decoy.getEyePosition().add(0, -0.6, 0), 7);
        }
    }

    private boolean intact(ServerPlayer player) {
        return decoy.isAlive() && !decoy.isRemoved() && decoy.level() == player.level()
                && decoy.distanceToSqr(player) <= RANGE * RANGE && decoy.distanceToSqr(attacker) <= RANGE * RANGE
                && DimensionPower.permits(player, SCARAB_GUARD, decoy.position());
    }

    static void stop(ServerPlayer player) {
        var guard = GUARDS.remove(player);
        if (guard == null) return;
        if (guard.swarm != null) guard.swarm.discard();
        else guard.dismiss();
    }

    private void dismiss() {
        if (attacker.getTarget() == decoy) attacker.setTarget(null);
        var brain = attacker.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == decoy) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        }
        decoy.discard();
    }

    private boolean shatter(ServerPlayer player, boolean manual) {
        int rank = DimensionAdaptations.benefit(player, SCARAB_GUARD);
        long now = player.level().getGameTime();
        if (swarm != null || !intact(player) || !valid(player, attacker)
                || !parry.draws(attacker.getUUID(), now, rank) || manual && !parry.releases(now, rank)) return false;
        Vec3 center = decoy.position().add(0, 1, 0);
        dismiss();
        burst(player.serverLevel(), center, 24);
        if (parry.releases(now, rank)) swarm = DimensionScarabSwarm.release(player, center);
        if (swarm == null) GUARDS.remove(player);
        return true;
    }

    private static void burst(ServerLevel level, Vec3 center, int count) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState()),
                center.x, center.y, center.z, count, 0.24, 0.4, 0.24, 0.09);
    }

    private static final class SandDouble extends ArmorStand {
        private final UUID owner;

        SandDouble(ServerPlayer player) {
            super(player.serverLevel(), player.getX(), player.getY(), player.getZ());
            owner = player.getUUID();
            setYRot(player.getYRot());
            setShowArms(true);
            setNoBasePlate(true);
            setNoGravity(true);
            setCustomName(Component.literal("Sand double"));
            setCustomNameVisible(true);
        }

        @Override public boolean shouldBeSaved() { return false; }
        @Override public boolean isIgnoringBlockTriggers() { return true; }
        @Override public boolean attackable() { return true; }
        @Override public boolean canTakeItem(ItemStack stack) { return false; }

        @Override
        public boolean hurt(DamageSource source, float damage) {
            var player = ((ServerLevel) level()).getServer().getPlayerList().getPlayer(owner);
            var guard = GUARDS.get(player);
            return damage > 0 && guard != null && guard.decoy == this && source.getEntity() == guard.attacker
                    && guard.shatter(player, false);
        }

        @Override
        public InteractionResult interactAt(Player actor, Vec3 point, InteractionHand hand) {
            if (actor instanceof ServerPlayer player && player.getUUID().equals(owner) && player.distanceToSqr(this) <= 16
                    && player.hasLineOfSight(this)) {
                var guard = GUARDS.get(player);
                if (guard != null && guard.decoy == this && guard.shatter(player, true)) return InteractionResult.SUCCESS;
            }
            return InteractionResult.FAIL;
        }
    }
}
