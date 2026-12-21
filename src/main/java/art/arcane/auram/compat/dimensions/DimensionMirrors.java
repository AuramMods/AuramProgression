package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.TWILIGHT_RECOVERY;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionMirrors {
    private static final Map<ServerPlayer, List<Image>> IMAGES = new WeakHashMap<>();

    private DimensionMirrors() {}

    static void install() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, DimensionMirrors::intercept);
        DimensionEffects.track(DimensionMirrors::tick, DimensionMirrors::dismiss);
        action(TWILIGHT_RECOVERY, (player, rank) -> rank >= 2 && struck(player) != null ? "Shatter image · Recover its hit" : null,
                (player, rank) -> {
                    var image = struck(player);
                    if (image == null || rank < 2 || player.getHealth() >= player.getMaxHealth()) return;
                    image.discard();
                    player.heal(image.damage);
                });
    }

    static int count(int rank, float health, float maxHealth) {
        return rank <= 0 || health <= 0 || health > 0.4F * maxHealth ? 0 : rank == 3 ? 3 : 1;
    }

    private static Image struck(ServerPlayer player) {
        var images = IMAGES.get(player);
        if (images == null) return null;
        for (var image : images) {
            if (image.damage > 0 && image.valid(player) && player.hasLineOfSight(image)) return image;
        }
        return null;
    }

    private static void dismiss(ServerPlayer player) {
        var images = IMAGES.remove(player);
        if (images != null) images.forEach(Image::discard);
    }

    private static void intercept(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var images = IMAGES.get(player);
        if (images == null) return;
        for (var image : images) {
            if (image.distanceToSqr(player) <= 9 && player.hasLineOfSight(image) && image.hurt(event.getSource(), event.getAmount())) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private static void tick(ServerPlayer player) {
        var images = IMAGES.get(player);
        if (images == null && (player.getHealth() > player.getMaxHealth() * 0.4F || DimensionEffects.remaining(player, "lich_images") > 0)) return;
        int rank = benefit(player, TWILIGHT_RECOVERY);
        if (images == null) {
            int count = count(rank, player.getHealth(), player.getMaxHealth());
            if (count == 0) return;
            images = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                var offset = forward(player).yRot(index * 2.094395F).scale(1.15);
                var point = player.position().add(offset);
                if (!passage(player, TWILIGHT_RECOVERY, player, point)) point = player.position();
                if (!permits(player, TWILIGHT_RECOVERY, point)) continue;
                var image = new Image(player, point, rank);
                if (player.level().noCollision(image, image.getBoundingBox()) && player.serverLevel().addFreshEntity(image)) images.add(image);
            }
            if (images.isEmpty()) return;
            IMAGES.put(player, images);
            DimensionEffects.useCooldown(player, "lich_images", 30);
            tell(player, "Lich's Last Trick · Mirrors for 6s · Ready in 30s");
        }
        images.removeIf(image -> {
            if (rank >= image.rank && image.valid(player)) return false;
            image.discard();
            return true;
        });
        if (images.isEmpty()) {
            IMAGES.remove(player);
            return;
        }
        if (player.tickCount % 4 != 0) return;
        for (var image : images) {
            player.serverLevel().sendParticles(ParticleTypes.REVERSE_PORTAL, image.getX(), image.getY() + 1, image.getZ(), 8, 0.28, 0.6, 0.28, 0.04);
        }
        for (var mob : nearby(player, TWILIGHT_RECOVERY, player.position(), 12)) {
            var brain = mob.getBrain();
            boolean memory = brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                    && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == player;
            if (mob.getTarget() != player && !memory) continue;
            for (var image : images) {
                if (image.damage > 0 || !mob.hasLineOfSight(image)) continue;
                if (mob.getTarget() == player) mob.setTarget(image);
                if (memory) brain.setMemory(MemoryModuleType.ATTACK_TARGET, image);
                break;
            }
        }
    }

    private static final class Image extends ArmorStand {
        final UUID owner;
        final long expires;
        final int rank;
        float damage;

        Image(ServerPlayer player, Vec3 point, int rank) {
            super(player.serverLevel(), point.x, point.y, point.z);
            owner = player.getUUID();
            expires = player.level().getGameTime() + 120;
            this.rank = rank;
            setYRot(player.getYRot());
            setShowArms(true);
            setNoBasePlate(true);
            setNoGravity(true);
            setCustomName(player.getName());
            setCustomNameVisible(true);
        }

        boolean valid(ServerPlayer player) {
            return isAlive() && level() == player.level() && level().getGameTime() < expires
                    && distanceToSqr(player) <= 256 && permits(player, TWILIGHT_RECOVERY, position());
        }

        @Override public boolean shouldBeSaved() { return false; }
        @Override public boolean isIgnoringBlockTriggers() { return true; }
        @Override public boolean attackable() { return damage == 0; }
        @Override public boolean canTakeItem(ItemStack stack) { return false; }
        @Override public InteractionResult interactAt(Player actor, Vec3 point, InteractionHand hand) { return InteractionResult.FAIL; }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            if (damage != 0 || !(amount > 0) || !Float.isFinite(amount) || !(source.getEntity() instanceof Mob attacker)
                    || source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.IS_EXPLOSION)) return false;
            var player = ((ServerLevel) level()).getServer().getPlayerList().getPlayer(owner);
            if (player == null || !valid(player) || benefit(player, TWILIGHT_RECOVERY) < rank || !hostile(player, TWILIGHT_RECOVERY, attacker)
                    || attacker.distanceToSqr(this) > 256 || !hasLineOfSight(attacker)) return false;
            damage = amount;
            if (rank == 1) discard();
            else {
                setCustomName(Component.literal("Cracked mirror"));
                tell(player, "Mirror struck · Use Adapt action to heal");
            }
            if (attacker.getTarget() == this) attacker.setTarget(null);
            var brain = attacker.getBrain();
            if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET) && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == this) {
                brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            }
            if (rank == 3) reflect(player, attacker);
            return true;
        }

        private void reflect(ServerPlayer player, Mob attacker) {
            var start = getEyePosition();
            var target = attacker.getEyePosition();
            var end = VisibilityFields.clippedEnd(player, start, target);
            if (end == null || end.distanceToSqr(target) > 0.01 || !route(player, TWILIGHT_RECOVERY, start, end)) return;
            for (int step = 0; step < 16; step++) {
                var point = start.lerp(end, step / 16D);
                player.serverLevel().sendParticles(ParticleTypes.END_ROD, point.x, point.y, point.z, 1, 0, 0, 0, 0);
            }
            attacker.hurt(player.damageSources().indirectMagic(this, player), Math.min(damage, 12));
        }
    }
}
