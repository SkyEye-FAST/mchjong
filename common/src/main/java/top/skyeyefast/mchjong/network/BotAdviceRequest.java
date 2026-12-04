package top.skyeyefast.mchjong.network;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Requests the sender's own position, or an index from the named server bot. */
public record BotAdviceRequest(UUID requestId, BlockPos pos, UUID tableId, UUID incarnation,
                               long decision, String botId) implements CustomPacketPayload {
    public static final Type<BotAdviceRequest> TYPE = new Type<>(MahjongContent.id("bot_advice_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BotAdviceRequest> CODEC = new StreamCodec<>() {
        @Override public BotAdviceRequest decode(RegistryFriendlyByteBuf buffer) {
            return TablePayloadCodecs.requireEnd(buffer, new BotAdviceRequest(buffer.readUUID(),
                buffer.readBlockPos(), buffer.readUUID(), buffer.readUUID(), buffer.readVarLong(), buffer.readUtf(64)));
        }

        @Override public void encode(RegistryFriendlyByteBuf buffer, BotAdviceRequest value) {
            buffer.writeUUID(value.requestId());
            buffer.writeBlockPos(value.pos());
            buffer.writeUUID(value.tableId());
            buffer.writeUUID(value.incarnation());
            buffer.writeVarLong(value.decision());
            buffer.writeUtf(value.botId(), 64);
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
