package art.arcane.auram.playtest;

import art.arcane.adapt.api.player.LearnOptions;
import art.arcane.adapt.platform.value.Id;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

import static art.arcane.auram.playtest.DimensionIntegration.*;
import static art.arcane.auram.playtest.Playtest.*;

final class SandsightIntegration implements Playtest.Scenario {
    private static final Id ARID = Id.parse("auram:arid");
    private static final Id SIGHT = Id.parse("auram:arid/caravan_rations");
    private static final ResourceLocation ATUM = ResourceLocation.parse("atum:atum");
    private static final ResourceLocation MARS = ResourceLocation.parse("ad_astra:mars");
    private static final BlockPos START = new BlockPos(84, 88, 84);

    private record Pass(String label, ResourceLocation dimension) {}
    private static final List<Pass> PASSES = List.of(new Pass("atum-on", ATUM), new Pass("atum-off", ATUM),
            new Pass("mars-off", MARS), new Pass("mars-on", MARS));
    private enum Stage { STOCK, COVER, LEE, PRIVATE, SHARED, OUTSIDE, RETURN, DISABLED }
    private static final Stage[] STAGES = Stage.values();

    private final Readout owner = new Readout();
    private final Readout follower = new Readout();
    private ServerPlayer guide;
    private ServerPlayer guest;
    private int index;
    private int settleUntil;

    @Override
    public boolean tick(MinecraftServer server, int ticks) throws Exception {
        if (ticks == 10) {
            guide = join(server, "DuneGuide", owner::receive);
            guest = join(server, "DuneGuest", follower::receive);
        }
        if (ticks < 60 || ticks % 5 != 0 || ticks < settleUntil || profile(guide) == null || profile(guest) == null) return false;
        var pass = PASSES.get(index / STAGES.length);
        var stage = STAGES[index % STAGES.length];
        if (settleUntil == 0) {
            if (index == 0 && !(enterOverworld(guide) & enterOverworld(guest))) return false;
            advance(server, pass, stage);
            settleUntil = ticks + (stage == Stage.STOCK ? 100 : 20);
            return false;
        }
        float guideDust = dust(guide);
        float guestDust = dust(guest);
        if (!(guideDust >= .4F && guestDust >= .4F)) {
            check(ticks - settleUntil < 480, "Missing blowing sand: " + guideDust + ", " + guestDust);
            return false;
        }
        verify(pass, stage);
        LogUtils.getLogger().info("PLAYTEST {} server packets passed, dust {}/{}, cover {}, lee {}, wake {}/{}",
                this, guideDust, guestDust, owner.cover, owner.lee, owner.wake != null, follower.wake != null);
        settleUntil = 0;
        if (index + 1 == PASSES.size() * STAGES.length) return true;
        index++;
        return false;
    }

    private void advance(MinecraftServer server, Pass pass, Stage stage) throws Exception {
        switch (stage) {
            case STOCK -> {
                if (index == 0) {
                    var board = server.getScoreboard();
                    var team = board.addPlayerTeam("Caravan");
                    board.addPlayerToTeam(guide.getScoreboardName(), team);
                    board.addPlayerToTeam(guest.getScoreboardName(), team);
                    server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
                    server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                    command(server, "time set noon");
                } else {
                    enabled(guide, SIGHT, true);
                    check(profile(guide).unlearn(SIGHT, 0, LearnOptions.paying()).succeeded(), "Reset Sandsight to stock");
                }
                if (!guide.level().dimension().location().equals(pass.dimension)) scene(server, pass.dimension);
            }
            case COVER -> {
                proof(guide, "arid/oasis");
                if (index == 1) {
                    locked(guest, ARID, SIGHT);
                    profile(guide).runtime().getData().giveMasterXp(10000);
                    profile(guide).skill(ARID).addKnowledge(100);
                }
                purchase(guide, ARID, SIGHT, 1);
            }
            case LEE -> purchase(guide, ARID, SIGHT, 2);
            case PRIVATE -> {
                purchase(guide, ARID, SIGHT, 3);
                check(command(guest, "sandsight follow DuneGuide") == 0, "Joined before leader consent");
                check(command(guide, "sandsight lead") == 1, "Could not lead");
            }
            case SHARED -> check(command(guest, "sandsight follow DuneGuide") == 1, "Could not join caravan");
            case OUTSIDE -> faceWall(guide, guide.serverLevel(), START.south(6));
            case RETURN -> faceWall(guide, guide.serverLevel(), START);
            case DISABLED -> enabled(guide, SIGHT, false);
        }
    }

    private void verify(Pass pass, Stage stage) {
        boolean personal = stage != Stage.STOCK && stage != Stage.DISABLED;
        boolean shared = stage == Stage.SHARED || stage == Stage.RETURN;
        boolean leading = shared || stage == Stage.PRIVATE || stage == Stage.OUTSIDE;
        check(owner.personal == personal && !follower.personal, "Personal relief leaked or missing");
        check((owner.wake != null) == leading && (follower.wake != null) == shared, "Windbreak recipients");
        check(follower.cover == null && follower.lee == null && follower.downwind == null, "Guest received directions");
        checkWeather(owner, pass.dimension, personal);
        checkWeather(follower, pass.dimension, shared);
        if (!personal) {
            check(owner.cover == null && owner.lee == null && owner.downwind == null, "Stale directions");
            return;
        }
        var wall = START.west(12).above().south(stage == Stage.OUTSIDE ? 6 : 0);
        check(wall.equals(owner.cover), "Expected cover at " + wall + ", got " + owner.cover);
        if (stage == Stage.COVER) {
            check(owner.lee == null && owner.downwind == null, "Rank I exposed rank II directions");
        } else {
            check(wall.east().equals(owner.lee) && owner.downwind == Direction.EAST, "Wrong lee or wind");
        }
        if (leading) {
            check(owner.wake.distanceTo(guide.getEyePosition()) < .01 && owner.end.x > owner.wake.x
                    && Math.abs(owner.wake.distanceTo(owner.end) - 16) < .01, "Expected 16-block lane from guide");
        }
        if (shared) {
            check(owner.wake.equals(follower.wake) && owner.end.equals(follower.end), "Crew saw a different lane");
        }
    }

    private static void checkWeather(Readout frame, ResourceLocation dimension, boolean active) {
        check(frame.dust == active && frame.nativeStorm == (active && dimension.equals(ATUM))
                && (!active || dimension.equals(frame.dimension)), "Wrong storm flags for " + dimension);
    }

    private static float dust(ServerPlayer actor) throws ReflectiveOperationException {
        var sample = (float[]) Class.forName("art.arcane.auram.weather.OverworldWeather")
                .getMethod("blowingSand", ServerLevel.class, BlockPos.class)
                .invoke(null, actor.serverLevel(), BlockPos.containing(actor.getEyePosition()));
        return sample == null ? 0 : sample[0];
    }

    private static void faceWall(ServerPlayer actor, ServerLevel level, BlockPos feet) {
        actor.teleportTo(level, feet.getX() + .5, feet.getY(), feet.getZ() + .5, 90, 0);
        actor.setDeltaMovement(Vec3.ZERO);
        actor.setOnGround(true);
    }

    private void scene(MinecraftServer server, ResourceLocation dimension) throws Exception {
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        check(level != null, "Missing " + dimension);
        for (var pos : BlockPos.betweenClosed(56, 87, 58, 103, 87, 110)) {
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
            for (int height = top - 1; height > pos.getY(); height--) {
                level.setBlockAndUpdate(pos.atY(height), Blocks.AIR.defaultBlockState());
            }
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        for (var pos : BlockPos.betweenClosed(72, 88, 78, 72, 93, 90)) {
            boolean lit = pos.getZ() == 84 || pos.getY() == 90;
            level.setBlockAndUpdate(pos, (lit ? Blocks.SEA_LANTERN : Blocks.BLACK_CONCRETE).defaultBlockState());
        }
        for (var pos : BlockPos.betweenClosed(56, 88, 58, 56, 99, 110)) {
            if (Math.abs(pos.getZ() - 84) < 17) continue;
            level.setBlockAndUpdate(pos, (pos.getZ() % 5 == 0 ? Blocks.SEA_LANTERN : Blocks.BLACK_CONCRETE).defaultBlockState());
        }
        for (var actor : List.of(guide, guest)) {
            actor.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 30000, 4, false, false));
        }
        faceWall(guide, level, START);
        faceWall(guest, level, START.east(10));
        if (dimension.equals(ATUM)) {
            command(server, "execute in atum:atum run fillbiome 76 80 74 99 100 94 minecraft:desert");
            command(server, "execute in atum:atum run fillbiome 80 84 80 87 95 87 atum:oasis");
            command(server, "execute as DuneGuide at @s run atumweather sandstorm 1200");
        }
        String weather = "execute as DuneGuide at @s run weather ";
        command(server, weather + "speed 10 30");
        command(server, weather + "affect pressure 100 18 1200");
        for (int gust = 0; gust < 7; gust++) command(server, weather + "affect wind 100 0 18 1200");
    }

    @Override
    public String toString() {
        return "scene:881 " + PASSES.get(index / STAGES.length).label + "-"
                + STAGES[index % STAGES.length].name().toLowerCase(Locale.ROOT);
    }
}
