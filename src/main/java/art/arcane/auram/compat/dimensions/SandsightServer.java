package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.policy.AdaptPolicies;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.auram.compat.adapt.AuramAdapt;
import art.arcane.auram.compat.adapt.GameplaySkillXp;
import art.arcane.auramprogression.visibility.AdaptActions;
import art.arcane.auramprogression.visibility.VisibilityShape;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.ModList;

import java.util.HashMap;
import java.util.UUID;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk.SANDSIGHT;
import static art.arcane.auram.compat.dimensions.Sandsight.Cell;

final class SandsightServer {
    private static final SandsightCrew CREW = new SandsightCrew();

    private record Traveler(ServerPlayer player, int rank, Sandsight.Storm storm, VisibilityShape wake) {}

    private SandsightServer() {}

    static void install() {
        AdaptActions.register(SANDSIGHT.id.toString(), SandsightServer::offer, SandsightServer::toggle);
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(SandsightServer::commands);
        bus.addListener(SandsightServer::tick);
        bus.addListener((ServerStoppedEvent event) -> CREW.clear());
    }

    static void leave(ServerPlayer player) {
        CREW.stop(player.getUUID());
    }

    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("sandsight")
                .then(Commands.literal("lead").executes(context -> lead(context.getSource().getPlayerOrException())))
                .then(Commands.literal("follow").then(Commands.argument("leader", EntityArgument.player())
                        .executes(context -> follow(context.getSource().getPlayerOrException(), EntityArgument.getPlayer(context, "leader")))))
                .then(Commands.literal("stop").executes(context -> stop(context.getSource().getPlayerOrException()))));
    }

    private static AdaptActions.Offer offer(ServerPlayer player) {
        if (CREW.following(player.getUUID()) != null) return new AdaptActions.Offer("Leave caravan", true);
        if (DimensionAdaptations.benefit(player, SANDSIGHT) != 3) return null;
        if (CREW.leading(player.getUUID())) return new AdaptActions.Offer("Lower windbreak", true);
        var storm = SandsightWeather.at(player);
        if (storm == null || storm.wind().lengthSqr() == 0) return null;
        return new AdaptActions.Offer("Raise windbreak for your team · Free · No cooldown", true);
    }

    private static boolean toggle(ServerPlayer player, AdaptActions.Phase phase) {
        if (phase != AdaptActions.Phase.START) return false;
        if (CREW.leading(player.getUUID()) || CREW.following(player.getUUID()) != null) stop(player);
        else lead(player);
        return false;
    }

    private static int stop(ServerPlayer player) {
        CREW.stop(player.getUUID());
        SandsightNetwork.clear(player);
        player.sendSystemMessage(Component.literal("You left the caravan."));
        return 1;
    }

    private static int lead(ServerPlayer player) {
        if (!player.isAlive() || DimensionAdaptations.benefit(player, SANDSIGHT) != 3) {
            player.sendSystemMessage(Component.literal("Turn on Sandsight III to lead a caravan."));
            return 0;
        }
        CREW.lead(player.getUUID());
        player.sendSystemMessage(Component.literal("Teammates within 16 blocks can join: /sandsight follow "
                + player.getScoreboardName() + ". Use /sandsight stop to lower the windbreak."));
        return 1;
    }

    private static int follow(ServerPlayer player, ServerPlayer leader) {
        if (!canFollow(player) || player.level() != leader.level() || !leader.isAlive()
                || player.distanceToSqr(leader) > Sandsight.RANGE * Sandsight.RANGE
                || DimensionAdaptations.benefit(leader, SANDSIGHT) != 3
                || !CREW.follow(player.getUUID(), leader.getUUID(), teammates(player, leader))) {
            player.sendSystemMessage(Component.literal("Choose a teammate within 16 blocks who used /sandsight lead."));
            return 0;
        }
        player.sendSystemMessage(Component.literal("Stay downwind within 16 blocks of " + leader.getScoreboardName()
                + " in blowing sand. Use /sandsight stop to leave."));
        return 1;
    }

    private static boolean canFollow(ServerPlayer player) {
        if (!player.isAlive() || !GameplaySkillXp.eligible(player)) return false;
        var profile = AuramAdapt.profile(player);
        return profile != null && !AdaptPolicies.suspended(profile.player())
                && profile.preferences().get(SANDSIGHT.id, CommonPreferences.ENABLED) == CommonPreferences.Toggle.ON
                && profile.preferences().get(SANDSIGHT.realm.adaptId, CommonPreferences.SKILL_ENABLED) == CommonPreferences.Toggle.ON
                && (profile.level(SANDSIGHT.id) == 0 || DimensionAdaptations.benefit(player, SANDSIGHT) > 0);
    }

    static boolean teammates(ServerPlayer player, ServerPlayer leader) {
        if (player.getTeam() != null && player.getTeam() == leader.getTeam()) return true;
        if (!ModList.get().isLoaded("ftbteams")) return false;
        var api = FTBTeamsAPI.api();
        return api.isManagerLoaded() && api.getManager().arePlayersInSameTeam(player.getUUID(), leader.getUUID());
    }

    private static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || level.getGameTime() % Sandsight.REFRESH != 0 || level.players().isEmpty()) return;
        var travelers = new HashMap<UUID, Traveler>();
        Sandsight.Terrain terrain = pos -> cell(level, pos);
        for (var player : level.players()) {
            UUID id = player.getUUID();
            int rank = player.isAlive() ? DimensionAdaptations.benefit(player, SANDSIGHT) : 0;
            if (CREW.leading(id) && rank < 3) CREW.stop(id);
            UUID following = CREW.following(id);
            if (following != null) {
                var leader = level.getServer().getPlayerList().getPlayer(following);
                if (leader == null || leader.level() != level || !canFollow(player) || !teammates(player, leader)) CREW.stop(id);
            }
            var storm = rank > 0 || CREW.following(id) != null ? SandsightWeather.at(player) : null;
            if (storm == null) {
                SandsightNetwork.clear(player);
                continue;
            }
            var wake = CREW.leading(id) ? Sandsight.windbreak(id, player.getEyePosition(), storm.wind(), level.getGameTime(), terrain) : null;
            travelers.put(id, new Traveler(player, rank, storm, wake));
        }
        for (var traveler : travelers.values()) {
            var player = traveler.player;
            var eye = player.getEyePosition();
            var leader = travelers.get(CREW.following(player.getUUID()));
            var wake = traveler.wake;
            if (leader != null && leader.wake != null && Sandsight.inside(leader.wake, eye, terrain)) wake = leader.wake;
            if (traveler.rank == 0 && wake == null) {
                SandsightNetwork.clear(player);
                continue;
            }
            var survey = Sandsight.Survey.EMPTY;
            if (traveler.rank > 0 && AuramAdapt.profile(player).preferences().get(SANDSIGHT.id, DimensionAdaptations.DIRECTIONS)
                    == CommonPreferences.Toggle.ON) {
                survey = Sandsight.survey(terrain, eye, player.getYRot(), traveler.rank, traveler.storm.wind());
            }
            SandsightNetwork.send(player, traveler.rank > 0, traveler.storm, survey, wake);
        }
    }

    private static Cell cell(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) return Cell.BLOCKED;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return Cell.BLOCKED;
        var state = chunk.getBlockState(pos);
        if (!state.getFluidState().isEmpty() || state.is(BlockTags.FIRE) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW)) return Cell.BLOCKED;
        if (state.isCollisionShapeFullBlock(level, pos)) return Cell.SOLID;
        return state.getCollisionShape(level, pos).isEmpty() ? Cell.OPEN : Cell.BLOCKED;
    }
}
