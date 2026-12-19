package art.arcane.auram.compat.adapt;

import io.netty.util.AttributeKey;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.UUID;

public final class InsightFocusNetwork {
    private static final String VERSION = "1";
    private static final int SELECTION_TIMEOUT = 100;
    private static final AttributeKey<Selection> SELECTION = AttributeKey.valueOf("auram:insight_selection");
    private static final AttributeKey<Double> RANGE = AttributeKey.valueOf("auram:insight_range");
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath("auram", "insight_focus"))
            .networkProtocolVersion(() -> VERSION)
            .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
            .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
            .simpleChannel();

    private record Focus(ResourceLocation dimension, UUID target) {}
    private record Range(double blocks) {}
    private record Selection(ServerPlayer owner, Focus focus, int receivedAt) {}

    private InsightFocusNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(Focus.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((focus, buffer) -> {
                    buffer.writeResourceLocation(focus.dimension());
                    buffer.writeNullable(focus.target(), FriendlyByteBuf::writeUUID);
                })
                .decoder(buffer -> new Focus(buffer.readResourceLocation(), buffer.readNullable(FriendlyByteBuf::readUUID)))
                .consumerMainThread((focus, context) -> {
                    ServerPlayer sender = context.get().getSender();
                    if (sender != null && sender.level().dimension().location().equals(focus.dimension())) {
                        context.get().getNetworkManager().channel().attr(SELECTION).set(focus.target() == null
                                ? null : new Selection(sender, focus, sender.getServer().getTickCount()));
                    }
                }).add();
        CHANNEL.messageBuilder(Range.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((range, buffer) -> buffer.writeDouble(range.blocks()))
                .decoder(buffer -> new Range(buffer.readDouble()))
                .consumerMainThread((range, context) -> {
                    if (Double.isFinite(range.blocks()) && range.blocks() >= 0D) {
                        context.get().getNetworkManager().channel().attr(RANGE).set(range.blocks());
                    }
                }).add();
    }

    public static boolean supported(Connection connection) {
        return connection != null && (connection.isMemoryConnection() || CHANNEL.isRemotePresent(connection));
    }

    public static void sendFocus(ResourceLocation dimension, UUID target) {
        CHANNEL.sendToServer(new Focus(dimension, target));
    }

    public static double range(Connection connection, double fallback) {
        if (connection == null) return fallback;
        Double range = connection.channel().attr(RANGE).get();
        return range == null ? fallback : range;
    }

    public static LivingEntity selectedTarget(ServerPlayer viewer, double range) {
        Connection connection = viewer.connection.connection;
        var rangeAttribute = connection.channel().attr(RANGE);
        Double previous = rangeAttribute.get();
        if (previous == null || previous != range) {
            rangeAttribute.set(range);
            CHANNEL.sendTo(new Range(range), connection, NetworkDirection.PLAY_TO_CLIENT);
        }

        Selection selection = connection.channel().attr(SELECTION).get();
        if (selection == null || selection.owner() != viewer
                || viewer.getServer().getTickCount() - selection.receivedAt() > SELECTION_TIMEOUT
                || !viewer.level().dimension().location().equals(selection.focus().dimension())) return null;
        if (!(viewer.serverLevel().getEntity(selection.focus().target()) instanceof LivingEntity target)
                || target == viewer || target instanceof ArmorStand || !target.isAlive()
                || target.isSpectator() || target.isInvisible()) return null;

        return range > 0D && target.getBoundingBox().distanceToSqr(viewer.getEyePosition()) <= range * range
                ? target : null;
    }
}
