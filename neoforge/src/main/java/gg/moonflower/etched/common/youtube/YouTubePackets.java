package gg.moonflower.etched.common.youtube;

import gg.moonflower.etched.client.radio.source.YouTubeInputStream;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Ordered, pull-based playback. At most one reply is outstanding per listening device. */
public final class YouTubePackets {
    public static final int CHUNK_SIZE = 16 * 1024;
    public static final int OK = 0, FAILED = 1, DISABLED = 2, BUSY = 3, SIGN_IN = 4;

    private YouTubePackets() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(Request.TYPE, Request.CODEC, (packet, context) ->
                YouTubeServer.handle((ServerPlayer) context.player(), packet));
        registrar.playToClient(Reply.TYPE, Reply.CODEC, (packet, context) -> YouTubeInputStream.receive(packet));
    }

    /** A nonempty ID opens a stream. Subsequent requests read the next chunk or stop. */
    public record Request(int stream, String videoId, boolean stop) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("etched", "youtube_request"));
        static final StreamCodec<ByteBuf, Request> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Request::stream, ByteBufCodecs.stringUtf8(11), Request::videoId,
                ByteBufCodecs.BOOL, Request::stop, Request::new);

        @Override public Type<Request> type() { return TYPE; }
    }

    /** Empty audio ends the stream. Status distinguishes clean EOF from a failed request. */
    public record Reply(int stream, int status, byte[] audio) implements CustomPacketPayload {
        static final Type<Reply> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("etched", "youtube_reply"));
        static final StreamCodec<ByteBuf, Reply> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Reply::stream, ByteBufCodecs.VAR_INT, Reply::status,
                ByteBufCodecs.byteArray(CHUNK_SIZE), Reply::audio, Reply::new);

        @Override public Type<Reply> type() { return TYPE; }
    }
}
