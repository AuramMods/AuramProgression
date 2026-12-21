package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.*;
import static art.arcane.auram.compat.dimensions.DimensionAdaptations.benefit;
import static art.arcane.auram.compat.dimensions.DimensionPower.*;

final class DimensionHellscape {
    private static final Set<ServerPlayer> HEAT = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<ServerPlayer, MobEffectInstance> CROWNS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> LEAPS = new WeakHashMap<>();

    private DimensionHellscape() {}

    static void install() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, DimensionHellscape::fire);
        bus.addListener(EventPriority.LOWEST, DimensionHellscape::strike);
        bus.addListener(DimensionHellscape::catchWither);
        DimensionEffects.track(DimensionHellscape::tick, player -> {
            HEAT.remove(player);
            LEAPS.remove(player);
            CROWNS.remove(player);
        });
        action(CINDER_STOMACH, (player, rank) -> {
            if (rank < 2 || !HEAT.contains(player)) return null;
            return rank == 3 && furnace(player) != null ? "Fuel furnace · 1 stored flame" : "Breathe fire · 1 stored flame";
        }, DimensionHellscape::spendHeat);
        action(ASHEN_EDGE, (player, rank) -> magma(player) ? "Magma leap · Free · 8s" : null, (player, rank) -> {
            var velocity = forward(player).scale(1.2).add(0, 0.72, 0);
            if (!magma(player) || !route(player, ASHEN_EDGE, player.position(), player.position().add(velocity))
                    || !DimensionEffects.useCooldown(player, ASHEN_EDGE.id.path(), 8)) return;
            move(player, velocity);
            if (rank >= 2) LEAPS.put(player, player.level().getGameTime() + 60);
        });
        action(WITHERING_RESOLVE, (player, rank) -> rank == 3 && CROWNS.containsKey(player) && skull(player) != null
                ? "Shatter skull · 1 Wither charge" : null, (player, rank) -> {
            var shot = skull(player);
            if (rank < 3 || shot == null || CROWNS.remove(player) == null) return;
            shot.discard();
            player.serverLevel().sendParticles(ParticleTypes.EXPLOSION, shot.getX(), shot.getY(), shot.getZ(), 3, 0.5, 0.5, 0.5, 0);
            for (var mob : nearby(player, WITHERING_RESOLVE, shot.position(), 5)) {
                if (player.hasLineOfSight(mob)) stun(mob, 60);
            }
        });
    }

    static float saturationAfter(float saturation, boolean resistant, int cooldown) {
        return !resistant && saturation >= 1 && cooldown == 0 ? saturation - 1 : saturation;
    }

    private static void fire(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getSource().is(DamageTypeTags.IS_FIRE)
                || event.getAmount() <= 0 || benefit(player, CINDER_STOMACH) == 0) return;
        var food = player.getFoodData();
        float after = saturationAfter(food.getSaturationLevel(), player.hasEffect(MobEffects.FIRE_RESISTANCE),
                DimensionEffects.remaining(player, "cinder_stomach"));
        if (after == food.getSaturationLevel() || !DimensionEffects.useCooldown(player, "cinder_stomach", 3)) return;
        food.setSaturation(after);
        player.clearFire();
        player.setSharedFlagOnFire(false);
        if (benefit(player, CINDER_STOMACH) >= 2) HEAT.add(player);
        event.setCanceled(true);
    }

    private static BlockPos furnace(ServerPlayer player) {
        var pos = aim(player, CINDER_STOMACH, 5);
        return pos != null && player.level().getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity ? pos : null;
    }

    static boolean acceptsHeat(int fuel, int result, int output, int limit, boolean matches) {
        return fuel <= 0 && result > 0 && matches && output + result <= limit;
    }

    private static boolean fuel(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var state = level.getBlockState(pos);
        var ref = ModRefs.player(player);
        var loc = new Loc(ref.world(), pos.getX(), pos.getY(), pos.getZ());
        if (!permits(player, CINDER_STOMACH, pos.getCenter()) || !player.mayBuild()
                || !AdaptApi.content().adaptation(CINDER_STOMACH.id).map(power -> power.canAccessChest(ref, loc)).orElse(false)
                || !(level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity furnace) || !furnace.canOpen(player)
                || !state.hasProperty(AbstractFurnaceBlock.LIT) || state.getValue(AbstractFurnaceBlock.LIT)) return false;
        var recipes = level.getRecipeManager();
        var recipe = state.is(Blocks.BLAST_FURNACE) ? recipes.getRecipeFor(RecipeType.BLASTING, furnace, level).orElse(null)
                : state.is(Blocks.SMOKER) ? recipes.getRecipeFor(RecipeType.SMOKING, furnace, level).orElse(null)
                : state.is(Blocks.FURNACE) ? recipes.getRecipeFor(RecipeType.SMELTING, furnace, level).orElse(null) : null;
        if (recipe == null) return false;
        var result = recipe.assemble(furnace, level.registryAccess());
        var output = furnace.getItem(2);
        ContainerData data = ObfuscationReflectionHelper.getPrivateValue(AbstractFurnaceBlockEntity.class, furnace, "f_58311_");
        if (data == null || !acceptsHeat(data.get(0), result.getCount(), output.getCount(), Math.min(furnace.getMaxStackSize(), result.getMaxStackSize()),
                output.isEmpty() || ItemStack.isSameItemSameTags(result, output))) return false;
        if (!level.setBlockAndUpdate(pos, state.setValue(AbstractFurnaceBlock.LIT, true))) return false;
        data.set(AbstractFurnaceBlockEntity.DATA_LIT_DURATION, 400);
        data.set(AbstractFurnaceBlockEntity.DATA_LIT_TIME, 400);
        furnace.setChanged();
        return true;
    }

    private static void spendHeat(ServerPlayer player, int rank) {
        if (rank < 2 || !HEAT.contains(player)) return;
        var pos = rank == 3 ? furnace(player) : null;
        if (pos != null) {
            if (fuel(player, pos)) HEAT.remove(player);
            else tell(player, "Need an idle, accessible furnace with room and a recipe.");
            return;
        }
        var eye = player.getEyePosition();
        var end = VisibilityFields.clippedEnd(player, eye, eye.add(player.getLookAngle().scale(8)));
        if (end == null || !VisibilityFields.clearCone(player, CINDER_STOMACH.id.toString(), 2, eye, end, 3, 60, true)) return;
        HEAT.remove(player);
        for (var mob : nearby(player, CINDER_STOMACH, eye, 9)) {
            var point = mob.getBoundingBox().getCenter();
            if (inCone(point.subtract(eye), end.subtract(eye)) && player.hasLineOfSight(mob) && !mob.fireImmune()) mob.setSecondsOnFire(4);
        }
        for (int step = 1; step <= 8; step++) {
            var point = eye.lerp(end, step / 8.0);
            player.serverLevel().sendParticles(ParticleTypes.FLAME, point.x, point.y, point.z, 4, step * 0.1, step * 0.1, step * 0.1, 0.01);
        }
    }

    static boolean inCone(Vec3 relative, Vec3 axis) {
        double along = relative.dot(axis) / axis.lengthSqr();
        return along > 0 && along <= 1 && relative.subtract(axis.scale(along)).lengthSqr() <= 9 * along * along;
    }

    private static boolean magma(ServerPlayer player) {
        return player.onGround() && !player.isPassenger() && player.level().getBlockState(player.blockPosition().below()).is(Blocks.MAGMA_BLOCK);
    }

    private static void tick(ServerPlayer player) {
        if (HEAT.contains(player) && benefit(player, CINDER_STOMACH) < 2) HEAT.remove(player);
        if (CROWNS.containsKey(player) && benefit(player, WITHERING_RESOLVE) < 2) CROWNS.remove(player);
        var leap = LEAPS.get(player);
        if (leap == null) return;
        int rank = benefit(player, ASHEN_EDGE);
        if (rank < 2 || leap <= player.level().getGameTime() || player.isPassenger()) {
            LEAPS.remove(player);
            return;
        }
        var velocity = player.getDeltaMovement();
        if (velocity.y > 0.1) return;
        Vec3 foot = player.position();
        var floor = BlockPos.containing(foot.add(0, -0.05, 0));
        if (!player.level().getFluidState(floor).is(FluidTags.LAVA)) floor = floor.below();
        if (!player.level().getFluidState(floor).is(FluidTags.LAVA)) {
            if (player.onGround() && !magma(player)) LEAPS.remove(player);
            return;
        }
        if (!DimensionPlatforms.lay(player, floor, true, rank)) return;
        for (var facing : net.minecraft.core.Direction.Plane.HORIZONTAL) DimensionPlatforms.lay(player, floor.relative(facing), true, rank);
        if (foot.y <= floor.getY() + 1.45) {
            player.resetFallDistance();
            if (foot.y < floor.getY() + 1 && player.level().noCollision(player, player.getBoundingBox().move(0, floor.getY() + 1 - foot.y, 0))) {
                player.teleportTo(foot.x, floor.getY() + 1, foot.z);
            }
            if (rank < 3 || !player.isSprinting()) LEAPS.remove(player);
        }
    }

    private static void catchWither(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !(event.player instanceof ServerPlayer player) || !player.hasEffect(MobEffects.WITHER)
                || CROWNS.containsKey(player) || benefit(player, WITHERING_RESOLVE) == 0 || DimensionEffects.remaining(player, "wither_crown") > 0) return;
        var effect = player.getEffect(MobEffects.WITHER);
        if (effect != null && player.removeEffect(MobEffects.WITHER)) {
            DimensionEffects.useCooldown(player, "wither_crown", 10);
            CROWNS.put(player, new MobEffectInstance(effect));
            tell(player, "Wither caught in your crown.");
        }
    }

    private static void strike(LivingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof ServerPlayer player) || !event.getSource().is(DamageTypes.PLAYER_ATTACK)
                || event.getAmount() <= 0 || !(event.getEntity() instanceof Mob mob) || !CROWNS.containsKey(player)
                || benefit(player, WITHERING_RESOLVE) < 2 || !hostile(player, WITHERING_RESOLVE, mob)) return;
        if (mob.addEffect(new MobEffectInstance(CROWNS.get(player)), player)) CROWNS.remove(player);
    }

    private static WitherSkull skull(ServerPlayer player) {
        var eye = player.getEyePosition();
        for (var shot : player.level().getEntitiesOfClass(WitherSkull.class, player.getBoundingBox().inflate(8))) {
            var relative = shot.position().subtract(eye);
            if (shot.getOwner() instanceof Mob && relative.lengthSqr() <= 64 && relative.dot(shot.getDeltaMovement()) < 0
                    && relative.normalize().dot(player.getLookAngle()) > 0.65 && player.hasLineOfSight(shot)
                    && permits(player, WITHERING_RESOLVE, shot.position())) return shot;
        }
        return null;
    }

    static void stun(Mob mob, int ticks) {
        mob.stopUsingItem();
        mob.getNavigation().stop();
        mob.setTarget(null);
        mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 9));
        mob.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 9));
    }
}
