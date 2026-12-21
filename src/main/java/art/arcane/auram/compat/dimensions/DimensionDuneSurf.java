package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.auramprogression.visibility.AdaptActions;
import art.arcane.auramprogression.visibility.VisibilityFields;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.DUNE_SURF;

final class DimensionDuneSurf {
    private static final ResourceLocation LIMESTONE = ResourceLocation.fromNamespaceAndPath("atum", "limestone_gravel");
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath("atum", "sand_layer");
    private static final UUID GUST = UUID.fromString("7ce20fd7-9432-46f9-b375-e0b77274fd65");
    private static final Map<ServerPlayer, Slide> RIDERS = new WeakHashMap<>();

    record Slide(Vec3 last, double speed, boolean charged, long grounded) {
        static Slide start(Vec3 feet, double speed, long now) {
            return new Slide(feet, Math.min(0.8, Math.max(0.52, speed)), false, now);
        }

        Slide advance(Vec3 feet, int rank, long now) {
            double descent = last.y - feet.y;
            if (rank == 0 || now - grounded > 10 || last.distanceToSqr(feet) > 36 || descent > 3 || descent < -1.05
                    || descent < -0.6 && (rank < 2 || !charged)) return null;
            boolean gust = rank >= 2 && (descent > 0.05 || charged && descent >= -0.05);
            return new Slide(feet, Math.max(speed, Math.min(0.8, speed + descent * 0.08)), gust, now);
        }

        Vec3 motion(Vec3 forward, double rise, boolean onGround) {
            return forward.scale(speed).add(0, (onGround ? 0 : rise) - 0.08, 0);
        }
    }

    private DimensionDuneSurf() {}

    static void addStats(int level, StatLines lines) {
        lines.addLore("I: " + DUNE_SURF.stat);
        if (level >= 2) lines.addLore("II: Each descent stores one gust. Ride it up a 1-block rise.");
        if (level >= 3) lines.addLore("III: Leave 1 second of dust that hides you from pursuing monsters.");
        lines.addLore("Unlock: " + DUNE_SURF.description);
        lines.addLore("Face downhill and hold Adapt action. Look to steer. Release to stop.");
        lines.addLore("No item cost. No cooldown. Turn off in Adapt.");
    }

    static void install() {
        AdaptActions.register(DUNE_SURF.id.toString(), player -> {
            if (RIDERS.containsKey(player)) return new AdaptActions.Offer("Release to stop Dune Surf", true);
            if (!canRide(player) || !player.onGround() || DimensionAdaptations.benefit(player, DUNE_SURF) == 0) return null;
            double slope = slope(player, direction(player));
            if (!Double.isFinite(slope)) return null;
            return new AdaptActions.Offer(slope < 0 ? "Hold to surf · Free · No cooldown" : "Face downhill to surf", slope < 0);
        }, DimensionDuneSurf::ride);
    }

    private static boolean canRide(ServerPlayer player) {
        return !player.isPassenger() && !player.isFallFlying() && !player.getAbilities().flying
                && !player.isInWaterOrBubble() && !player.isInLava() && !player.onClimbable();
    }

    private static Vec3 direction(ServerPlayer player) {
        return Vec3.directionFromRotation(0, player.getYRot());
    }

    private static boolean ride(ServerPlayer player, AdaptActions.Phase phase) {
        if (phase == AdaptActions.Phase.STOP) {
            stop(player);
            return false;
        }
        int rank = DimensionAdaptations.benefit(player, DUNE_SURF);
        if (rank == 0 || !canRide(player)) return false;
        long now = player.level().getGameTime();
        var previous = RIDERS.get(player);
        Vec3 forward = direction(player);
        double slope = slope(player, forward);
        if (!Double.isFinite(slope)) return false;
        if (phase == AdaptActions.Phase.START) {
            if (!player.onGround() || slope >= 0 || previous != null) return false;
            previous = Slide.start(player.position(), player.getDeltaMovement().horizontalDistance(), now);
        }
        if (previous == null) return false;
        if (!player.onGround() && (slope > 0 || now - previous.grounded >= 10 || player.getY() > previous.last.y)) return false;
        Slide slide = player.onGround() ? previous.advance(player.position(), rank, now) : previous;
        if (slide == null || slope > 0.6 && !slide.charged) return false;
        setGust(player, slope > 0.6);
        RIDERS.put(player, slide);
        if (previous.last.distanceToSqr(slide.last) > 0.01 && rank >= 3 && now % 2 == 0) {
            Vec3 center = previous.last.add(0, 1.15, 0);
            DimensionSight.of(player).dust(center, now);
            player.serverLevel().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState()),
                    center.x, center.y, center.z, 14, 0.55, 0.4, 0.55, 0.08);
        }
        player.setDeltaMovement(slide.motion(forward, slope, player.onGround()));
        player.hurtMarked = true;
        return true;
    }

    static void stop(ServerPlayer player) {
        if (RIDERS.remove(player) != null) setGust(player, false);
    }

    private static void setGust(ServerPlayer player, boolean active) {
        var step = player.getAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get());
        if (step == null) return;
        if (!active && step.getModifier(GUST) != null) {
            step.removeModifier(GUST);
        } else if (active && step.getModifier(GUST) == null && player.getStepHeight() < 1) {
            step.addTransientModifier(new AttributeModifier(GUST, "Dune Surf gust", 1.01 - player.getStepHeight(), AttributeModifier.Operation.ADDITION));
            player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, 0.4F, 1.6F);
            player.serverLevel().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY(), player.getZ(), 10, 0.3, 0.1, 0.3, 0.08);
        }
    }

    private static double slope(ServerPlayer player, Vec3 forward) {
        var level = player.serverLevel();
        BlockPos floor = player.onGround() ? player.getOnPos() : BlockPos.containing(player.position().add(0, -0.01, 0));
        Vec3 ahead = player.position().add(forward.scale(1.05));
        var sweep = player.getBoundingBox().expandTowards(forward.scale(1.05)).inflate(0.05, 1.1, 0.05);
        if (!level.getWorldBorder().isWithinBounds(sweep) || !VisibilityFields.loaded(level, sweep)
                || !DimensionPower.permits(player, DUNE_SURF, player.position())) return Double.NaN;
        if (player.onGround() && (!level.hasChunkAt(floor) || !Double.isFinite(surface(player, floor)))) return Double.NaN;
        if (!player.onGround() || floor.getX() != player.getBlockX() || floor.getZ() != player.getBlockZ()) ahead = player.position();
        BlockPos column = BlockPos.containing(ahead.x, floor.getY(), ahead.z);
        for (int offset = 1; offset >= -1; offset--) {
            var pos = column.above(offset);
            double height = surface(player, pos);
            if (!Double.isFinite(height)) continue;
            double rise = height - player.getY();
            if (Math.abs(rise) > 1.01 || !DimensionPower.permits(player, DUNE_SURF, pos.getCenter())
                    || !DimensionPower.route(player, DUNE_SURF, player.position(), ahead.add(0, rise, 0))
                    || !level.noCollision(player, player.getBoundingBox().move(ahead.x - player.getX(), Math.max(0, rise), ahead.z - player.getZ()))) return Double.NaN;
            return rise;
        }
        return Double.NaN;
    }

    private static double surface(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var state = level.getBlockState(pos);
        var id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (!state.getFluidState().isEmpty() || !(state.is(BlockTags.SAND) || state.is(Tags.Blocks.SAND)
                || state.is(Blocks.GRAVEL) || state.is(Tags.Blocks.GRAVEL) || LIMESTONE.equals(id) || LAYER.equals(id))) return Double.NaN;
        var shape = state.getCollisionShape(level, pos);
        return shape.isEmpty() ? Double.NaN : pos.getY() + shape.bounds().maxY;
    }
}
