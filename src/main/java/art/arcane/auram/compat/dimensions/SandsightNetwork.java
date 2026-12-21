package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.AuramProgression;
import art.arcane.auramprogression.visibility.VisibilityShape;
import io.netty.util.AttributeKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

final class SandsightNetwork {
    private static final String VERSION = "1";
    private static final AttributeKey<Boolean> VISIBLE = AttributeKey.valueOf("auram:sandsight");
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath(AuramProgression.MOD_ID, "sandsight"))
            .networkProtocolVersion(() -> VERSION)
            .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
            .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION)).simpleChannel();

    record Frame(ResourceLocation dimension, long expires, boolean personal, boolean nativeStorm, boolean dust,
                 Sandsight.Survey survey, VisibilityShape wake) {
        void write(FriendlyByteBuf out) {
            out.writeResourceLocation(dimension);
            out.writeLong(expires);
            out.writeBoolean(personal);
            out.writeBoolean(nativeStorm);
            out.writeBoolean(dust);
            out.writeNullable(survey.cover(), FriendlyByteBuf::writeBlockPos);
            out.writeNullable(survey.lee(), FriendlyByteBuf::writeBlockPos);
            out.writeNullable(survey.downwind(), FriendlyByteBuf::writeEnum);
            out.writeNullable(wake, (buffer, shape) -> {
                buffer.writeUUID(shape.owner());
                buffer.writeDouble(shape.start().x).writeDouble(shape.start().y).writeDouble(shape.start().z);
                buffer.writeDouble(shape.end().x).writeDouble(shape.end().y).writeDouble(shape.end().z);
            });
        }

        static Frame read(FriendlyByteBuf in) {
            var dimension = in.readResourceLocation();
            long expires = in.readLong();
            return new Frame(dimension, expires, in.readBoolean(), in.readBoolean(), in.readBoolean(),
                    new Sandsight.Survey(in.readNullable(FriendlyByteBuf::readBlockPos),
                            in.readNullable(FriendlyByteBuf::readBlockPos), in.readNullable(buf -> buf.readEnum(Direction.class))),
                    in.readNullable(buffer -> new VisibilityShape(VisibilityShape.Kind.WINDBREAK, buffer.readUUID(),
                            new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                            new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()), Sandsight.RADIUS, 3, expires)));
        }

        boolean active(ResourceLocation level, long time, Vec3 eye) {
            return dimension.equals(level) && time < expires && (personal || wake != null && Sandsight.inRange(wake, eye));
        }

        float nearPlane(float near, float far, Vec3 eye) {
            if (!nativeStorm || Math.abs(near - far * 0.15F) > 0.001F) return near;
            float range = personal ? Sandsight.RANGE : (float) eye.distanceTo(wake.start());
            return Math.max(near, Math.min(far - 0.01F, range));
        }
    }

    private SandsightNetwork() {}

    static void register() {
        CHANNEL.messageBuilder(Frame.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Frame::write).decoder(Frame::read)
                .consumerMainThread((frame, context) -> SandsightClient.receive(frame)).add();
    }

    static void clear(ServerPlayer player) {
        send(player, false, null, Sandsight.Survey.EMPTY, null);
    }

    static void send(ServerPlayer player, boolean personal, Sandsight.Storm storm, Sandsight.Survey survey, VisibilityShape wake) {
        var connection = player.connection.connection;
        var visible = connection.channel().attr(VISIBLE);
        if (storm == null && !Boolean.TRUE.equals(visible.get())) return;
        if (!connection.isMemoryConnection() && !CHANNEL.isRemotePresent(connection)) return;
        visible.set(storm != null);
        long expires = player.level().getGameTime() + Sandsight.LIFETIME;
        CHANNEL.sendTo(new Frame(player.level().dimension().location(), expires, personal,
                storm != null && storm.nativeStorm(), storm != null && storm.dust(), survey, wake), connection,
                NetworkDirection.PLAY_TO_CLIENT);
    }
}
