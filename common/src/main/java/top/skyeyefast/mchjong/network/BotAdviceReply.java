package top.skyeyefast.mchjong.network;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import top.skyeyefast.mchjong.engine.BotPosition;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Correlates an error, a seat-filtered position or a legal action index with one request. */
public record BotAdviceReply(UUID requestId, Kind kind, String error, BotPosition position,
                             int actionIndex) implements CustomPacketPayload {
    public enum Kind { ERROR, POSITION, ACTION }

    public static final Type<BotAdviceReply> TYPE = new Type<>(MahjongContent.id("bot_advice_reply"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BotAdviceReply> CODEC = new StreamCodec<>() {
        @Override public BotAdviceReply decode(RegistryFriendlyByteBuf buffer) {
            UUID requestId = buffer.readUUID();
            Kind kind = TablePayloadCodecs.readEnum(buffer, Kind.class);
            var reply = switch (kind) {
                case ERROR -> error(requestId, buffer.readUtf(32));
                case POSITION -> position(requestId, TableNetworking.JSON.fromJson(
                    buffer.readUtf(TableNetworking.VIEW_LIMIT), BotPosition.class));
                case ACTION -> action(requestId, buffer.readVarInt());
            };
            return TablePayloadCodecs.requireEnd(buffer, reply);
        }

        @Override public void encode(RegistryFriendlyByteBuf buffer, BotAdviceReply value) {
            buffer.writeUUID(value.requestId());
            TablePayloadCodecs.writeEnum(buffer, value.kind());
            switch (value.kind()) {
                case ERROR -> buffer.writeUtf(value.error(), 32);
                case POSITION -> buffer.writeUtf(TableNetworking.JSON.toJson(value.position()), TableNetworking.VIEW_LIMIT);
                case ACTION -> buffer.writeVarInt(value.actionIndex());
            }
        }
    };

    public static BotAdviceReply error(UUID requestId, String error) {
        return new BotAdviceReply(requestId, Kind.ERROR, error, null, -1);
    }

    public static BotAdviceReply position(UUID requestId, BotPosition position) {
        return new BotAdviceReply(requestId, Kind.POSITION, null, position, -1);
    }

    public static BotAdviceReply action(UUID requestId, int index) {
        return new BotAdviceReply(requestId, Kind.ACTION, null, null, index);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
