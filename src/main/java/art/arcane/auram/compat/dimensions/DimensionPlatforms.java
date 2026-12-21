package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.AuramProgression;
import net.minecraft.network.Connection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static art.arcane.auram.compat.dimensions.DimensionAdaptations.Perk;

public final class DimensionPlatforms {
    private static final Map<ServerLevel, List<Tile>> ACTIVE = new WeakHashMap<>();
    private static final Map<ServerPlayer, List<Tile>> SENT = new WeakHashMap<>();
    private static SimpleChannel channel;

    private DimensionPlatforms() {}

    record Tile(UUID owner, BlockPos floor, boolean lava, int rank, long expires) {
        boolean supports(UUID rider, long now, double feet) {
            return now < expires && feet >= floor.getY() + 0.99 && (rank == 3 || owner.equals(rider));
        }

        void write(FriendlyByteBuf out) {
            out.writeUUID(owner).writeBlockPos(floor).writeBoolean(lava).writeByte(rank).writeLong(expires);
        }

        static Tile read(FriendlyByteBuf in) {
            return new Tile(in.readUUID(), in.readBlockPos(), in.readBoolean(), in.readUnsignedByte(), in.readLong());
        }
    }

    private record Frame(ResourceLocation dimension, List<Tile> tiles) {}
    private record Jump() {}
    private record Outlines(ResourceLocation dimension, int[] ids) {}

    static void register() {
        channel = NetworkRegistry.ChannelBuilder
                .named(ResourceLocation.fromNamespaceAndPath(AuramProgression.MOD_ID, "dimension_platforms"))
                .networkProtocolVersion(() -> "1").clientAcceptedVersions(NetworkRegistry.acceptMissingOr("1"))
                .serverAcceptedVersions(NetworkRegistry.acceptMissingOr("1")).simpleChannel();
        channel.messageBuilder(Frame.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((frame, out) -> out.writeResourceLocation(frame.dimension).writeCollection(frame.tiles, (buf, tile) -> tile.write(buf)))
                .decoder(in -> new Frame(in.readResourceLocation(), in.readList(Tile::read)))
                .consumerMainThread((frame, context) -> DimensionPlatformClient.receive(frame.dimension, frame.tiles)).add();
        channel.messageBuilder(Jump.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder((jump, out) -> {}).decoder(in -> new Jump())
                .consumerMainThread((jump, context) -> DimensionHeavenly.jump(context.get().getSender())).add();
        channel.messageBuilder(Outlines.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((frame, out) -> out.writeResourceLocation(frame.dimension).writeVarIntArray(frame.ids))
                .decoder(in -> new Outlines(in.readResourceLocation(), in.readVarIntArray(12)))
                .consumerMainThread((frame, context) -> DimensionPlatformClient.outlines(frame.dimension, frame.ids)).add();
        channel.messageBuilder(DimensionEcho.Frame.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DimensionEcho.Frame::write).decoder(DimensionEcho.Frame::read)
                .consumerMainThread((frame, context) -> DimensionPlatformClient.echo(frame)).add();
    }

    static void echo(ServerPlayer player, DimensionEcho.Frame frame) {
        var connection = player.connection.connection;
        if (connection.isMemoryConnection() || channel.isRemotePresent(connection)) {
            channel.sendTo(frame, connection, NetworkDirection.PLAY_TO_CLIENT);
        }
    }

    static void outlines(ServerPlayer player, int[] ids) {
        var connection = player.connection.connection;
        if (connection.isMemoryConnection() || channel.isRemotePresent(connection)) {
            channel.sendTo(new Outlines(player.level().dimension().location(), ids), connection, NetworkDirection.PLAY_TO_CLIENT);
        }
    }

    static void jump(Connection connection) {
        if (channel != null && (connection.isMemoryConnection() || channel.isRemotePresent(connection))) channel.sendToServer(new Jump());
    }

    public static List<VoxelShape> collisions(Entity entity, Level level, AABB bounds, Vec3 movement, List<VoxelShape> original) {
        if (channel == null) return original;
        if (entity instanceof Mob mob && level instanceof ServerLevel server && server.getServer().isSameThread()) {
            original = DimensionNightowl.scales(mob, bounds.expandTowards(movement), original);
        }
        if (entity == null || movement.y >= 0 || entity.isSpectator()) return original;
        Player rider = entity instanceof Player player ? player : entity.getControllingPassenger() instanceof Player player ? player : null;
        if (rider == null) return original;
        var tiles = level.isClientSide ? DimensionPlatformClient.tiles(level) : ACTIVE.get(level);
        if (tiles == null || tiles.isEmpty()) return original;
        var sweep = bounds.expandTowards(movement);
        List<VoxelShape> result = original;
        for (var tile : tiles) {
            if (!tile.supports(rider.getUUID(), level.getGameTime(), bounds.minY)) continue;
            var shape = new AABB(tile.floor);
            if (!shape.intersects(sweep)) continue;
            if (result == original) result = new ArrayList<>(original);
            result.add(Shapes.create(shape));
        }
        return result;
    }

    static boolean lay(ServerPlayer owner, BlockPos floor, boolean lava, int rank) {
        var level = owner.serverLevel();
        var tile = new Tile(owner.getUUID(), floor.immutable(), lava, rank, level.getGameTime() + 60);
        if (!valid(level, owner, tile)) return false;
        var tiles = ACTIVE.computeIfAbsent(level, ignored -> new ArrayList<>());
        if (tiles.stream().noneMatch(other -> tile.owner.equals(other.owner) && floor.equals(other.floor) && lava == other.lava)) {
            tiles.add(tile);
        }
        return true;
    }

    private static boolean valid(ServerLevel level, ServerPlayer owner, Tile tile) {
        var floor = tile.floor;
        if (!level.hasChunkAt(floor) || !level.getWorldBorder().isWithinBounds(floor) || !level.isInWorldBounds(floor)) return false;
        if (tile.lava ? !level.getFluidState(floor).is(FluidTags.LAVA) || !level.isEmptyBlock(floor.above()) : !level.isEmptyBlock(floor)) return false;
        return DimensionPower.permits(owner, tile.lava ? Perk.ASHEN_EDGE : Perk.CLOUDSTEP, floor.getCenter());
    }

    static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var tiles = ACTIVE.get(level);
        if (tiles == null) return;
        long now = level.getGameTime();
        var clouds = new HashMap<UUID, Integer>();
        var crusts = new HashMap<UUID, Integer>();
        tiles.removeIf(tile -> tile.expires <= now || !(level.getPlayerByUUID(tile.owner) instanceof ServerPlayer owner)
                || (tile.lava ? crusts : clouds).computeIfAbsent(tile.owner,
                ignored -> DimensionAdaptations.benefit(owner, tile.lava ? Perk.ASHEN_EDGE : Perk.CLOUDSTEP)) < tile.rank
                || !valid(level, owner, tile));
        for (var viewer : level.players()) {
            var nearby = tiles.stream().filter(tile -> tile.floor.closerToCenterThan(viewer.position(), 32)
                    && (tile.rank == 3 || tile.owner.equals(viewer.getUUID()))).toList();
            if (now % 4 == 0) for (var tile : nearby) {
                level.sendParticles(viewer, tile.lava ? ParticleTypes.ASH : ParticleTypes.CLOUD, true,
                        tile.floor.getX() + 0.5, tile.floor.getY() + 1, tile.floor.getZ() + 0.5, 4, 0.26, 0.01, 0.26, 0);
            }
            if (nearby.equals(SENT.getOrDefault(viewer, List.of()))) continue;
            var connection = viewer.connection.connection;
            if (connection.isMemoryConnection() || channel.isRemotePresent(connection)) {
                channel.sendTo(new Frame(level.dimension().location(), nearby), connection, NetworkDirection.PLAY_TO_CLIENT);
                SENT.put(viewer, nearby);
            }
        }
        if (tiles.isEmpty()) ACTIVE.remove(level);
    }

    static void leave(ServerPlayer player) {
        SENT.remove(player);
        ACTIVE.values().forEach(tiles -> tiles.removeIf(tile -> tile.owner.equals(player.getUUID())));
    }

    static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ACTIVE.remove(level);
    }
}
