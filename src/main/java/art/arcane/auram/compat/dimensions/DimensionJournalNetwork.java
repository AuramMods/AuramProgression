package art.arcane.auram.compat.dimensions;

import io.netty.util.AttributeKey;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Sends personal chapter visibility separately from the quest team's shared progress. */
public final class DimensionJournalNetwork {
    private static final String VERSION = "1";
    private static final AttributeKey<Integer> ARRIVALS = AttributeKey.valueOf("auram:dimension_arrivals");
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath("auram", "dimension_journal"))
            .networkProtocolVersion(() -> VERSION)
            .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
            .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
            .simpleChannel();

    private record Arrivals(int mask) {}

    private DimensionJournalNetwork() {}

    public static void register() {
        SandsightNetwork.register();
        DimensionPlatforms.register();
        CHANNEL.messageBuilder(Arrivals.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((message, out) -> out.writeByte(message.mask()))
                .decoder(in -> new Arrivals(in.readUnsignedByte()))
                .consumerMainThread((message, context) -> context.get().getNetworkManager()
                        .channel().attr(ARRIVALS).set(message.mask()))
                .add();
    }

    public static void sync(ServerPlayer player) {
        Connection connection = player.connection.connection;
        if (connection.isMemoryConnection() || CHANNEL.isRemotePresent(connection)) {
            CHANNEL.sendTo(new Arrivals(DimensionProgress.arrivalMask(player)), connection,
                    NetworkDirection.PLAY_TO_CLIENT);
        }
    }

    public static boolean canSee(Connection connection, String chapter) {
        DimensionSkill realm = DimensionSkill.forChapter(chapter);
        if (realm == null) return true;
        Integer arrivals = connection == null ? null : connection.channel().attr(ARRIVALS).get();
        return arrivals != null && (arrivals & (1 << realm.ordinal())) != 0;
    }
}
