package top.skyeyefast.mchjong.network;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Requests the sender's own position, or an index from the named server bot. */
public record BotAdviceRequest(UUID requestId, BlockPos pos, UUID tableId, UUID incarnation,
                               long decision, String botId) implements MahjongPayload {
    public static final ResourceLocation TYPE = MahjongContent.id("bot_advice_request");
    public static BotAdviceRequest decode(FriendlyByteBuf buffer) {
        return TablePayloadCodecs.requireEnd(buffer, new BotAdviceRequest(buffer.readUUID(),
            buffer.readBlockPos(), buffer.readUUID(), buffer.readUUID(), buffer.readVarLong(), buffer.readUtf(64)));
    }

    @Override public void write(FriendlyByteBuf buffer) {
        buffer.writeUUID(this.requestId());
        buffer.writeBlockPos(this.pos());
        buffer.writeUUID(this.tableId());
        buffer.writeUUID(this.incarnation());
        buffer.writeVarLong(this.decision());
        buffer.writeUtf(this.botId(), 64);
    }

    @Override public ResourceLocation id() { return TYPE; }
}
