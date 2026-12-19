package art.arcane.auram.compat.adapt;

import art.arcane.adapt.api.event.KnowledgeGrantedEvent;
import art.arcane.adapt.platform.event.Handle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.function.Consumer;

public final class AdaptKnowledgeNetwork {
    private static final String VERSION = "1";
    private static final int MAX_SKILL_ID_LENGTH = 512;
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath("auram", "adapt_knowledge"))
            .networkProtocolVersion(() -> VERSION)
            .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
            .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
            .simpleChannel();
    private static Consumer<Gain> receiver = gain -> {};

    public record Gain(String skill, long amount, int level, double progress) {}

    private AdaptKnowledgeNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(Gain.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((gain, buffer) -> {
                    buffer.writeUtf(gain.skill(), MAX_SKILL_ID_LENGTH);
                    buffer.writeVarLong(gain.amount());
                    buffer.writeVarInt(gain.level());
                    buffer.writeDouble(gain.progress());
                })
                .decoder(buffer -> new Gain(buffer.readUtf(MAX_SKILL_ID_LENGTH), buffer.readVarLong(),
                        buffer.readVarInt(), buffer.readDouble()))
                .consumerMainThread((gain, context) -> {
                    if (gain.amount() > 0 && gain.level() >= 0 && Double.isFinite(gain.progress())) receiver.accept(gain);
                }).add();
    }

    public static void setReceiver(Consumer<Gain> handler) {
        receiver = handler;
    }

    public static final class Listener {
        @Handle
        public void onKnowledgeGranted(KnowledgeGrantedEvent event) {
            if (!event.player().isOnline()) return;
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) return;
            var player = server.getPlayerList().getPlayer(event.player().uuid());
            if (player != null) send(player, new Gain(event.lineKey(), event.amount(), event.level(), event.progress()));
        }
    }

    public static void send(ServerPlayer player, Gain gain) {
        if (player.connection == null || gain.skill().length() > MAX_SKILL_ID_LENGTH) return;
        var connection = player.connection.connection;
        if (connection.isMemoryConnection() || CHANNEL.isRemotePresent(connection)) {
            CHANNEL.sendTo(gain, connection, NetworkDirection.PLAY_TO_CLIENT);
        }
    }
}
