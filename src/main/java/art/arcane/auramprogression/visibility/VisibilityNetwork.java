package art.arcane.auramprogression.visibility;

import art.arcane.auramprogression.AuramProgression;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.List;

@Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class VisibilityNetwork {
    private static final String VERSION = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath(AuramProgression.MOD_ID, "visibility"))
            .networkProtocolVersion(() -> VERSION)
            .clientAcceptedVersions(VERSION::equals).serverAcceptedVersions(VERSION::equals).simpleChannel();

    private VisibilityNetwork() {}

    @SubscribeEvent
    public static void register(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Frame.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Frame::write).decoder(Frame::read)
                .consumerMainThread((frame, context) -> VisibilityClient.receive(frame)).add();
        CHANNEL.messageBuilder(Choices.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Choices::write).decoder(Choices::read)
                .consumerMainThread((message, context) -> AdaptActionKey.choices(message.choices)).add();
        CHANNEL.messageBuilder(Input.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder((input, data) -> data.writeUtf(input.id, 128).writeEnum(input.phase))
                .decoder(data -> new Input(data.readUtf(128), data.readEnum(AdaptActions.Phase.class)))
                .consumerMainThread((input, context) -> {
                    var player = context.get().getSender();
                    if (player != null) AdaptActions.input(player, input.id, input.phase);
                }).add();
    }

    private record Input(String id, AdaptActions.Phase phase) {}

    static void input(String id, AdaptActions.Phase phase) {
        CHANNEL.sendToServer(new Input(id, phase));
    }

    static void choices(ServerPlayer player, List<AdaptActions.Choice> choices) {
        CHANNEL.sendTo(new Choices(choices), player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    private record Choices(List<AdaptActions.Choice> choices) {
        void write(FriendlyByteBuf buffer) {
            buffer.writeCollection(choices, (data, choice) -> {
                data.writeUtf(choice.id());
                data.writeUtf(choice.offer().label());
                data.writeBoolean(choice.offer().ready());
            });
        }

        static Choices read(FriendlyByteBuf buffer) {
            return new Choices(buffer.readList(data -> new AdaptActions.Choice(data.readUtf(),
                    new AdaptActions.Offer(data.readUtf(), data.readBoolean()))));
        }
    }

    static void send(ServerPlayer viewer, List<VisibilityShape> fields) {
        CHANNEL.sendTo(new Frame(viewer.level().dimension().location(), viewer.level().getGameTime(), fields),
                viewer.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    record Frame(ResourceLocation dimension, long time, List<VisibilityShape> fields) {
        void write(FriendlyByteBuf buffer) {
            buffer.writeResourceLocation(dimension);
            buffer.writeLong(time);
            buffer.writeCollection(fields, (data, shape) -> {
                data.writeEnum(shape.kind());
                data.writeUUID(shape.owner());
                writePoint(data, shape.start());
                writePoint(data, shape.end());
                data.writeFloat(shape.radius());
                data.writeVarInt(shape.rank());
                data.writeVarInt((int) (shape.expires() - time));
                if (shape.lane()) data.writeUtf(shape.adaptationId()).writeBoolean(shape.shared());
            });
        }

        static Frame read(FriendlyByteBuf buffer) {
            var dimension = buffer.readResourceLocation();
            long time = buffer.readLong();
            return new Frame(dimension, time, buffer.readList(data -> {
                var kind = data.readEnum(VisibilityShape.Kind.class);
                var owner = data.readUUID();
                var start = readPoint(data);
                var end = readPoint(data);
                float radius = data.readFloat();
                int rank = data.readVarInt();
                long expires = time + data.readVarInt();
                if (kind == VisibilityShape.Kind.CLEAR || kind == VisibilityShape.Kind.CONE) {
                    return new VisibilityShape(kind, owner, start, end, radius, rank, expires, data.readUtf(), data.readBoolean());
                }
                return new VisibilityShape(kind, owner, start, end, radius, rank, expires);
            }));
        }

        private static void writePoint(FriendlyByteBuf buffer, Vec3 point) {
            buffer.writeDouble(point.x).writeDouble(point.y).writeDouble(point.z);
        }

        private static Vec3 readPoint(FriendlyByteBuf buffer) {
            return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        }
    }
}
