package top.skyeyefast.mchjong.network;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.world.MahjongContent;

/** A presentation acknowledgment or a skip vote bound to the session and hand decision. */
public record NextHandPayload(BlockPos pos, UUID tableId, UUID incarnation, long decision, boolean presented) implements MahjongPayload {
    public static final ResourceLocation TYPE = MahjongContent.id("next_hand");
    public static NextHandPayload decode(FriendlyByteBuf buffer) {
        return new NextHandPayload(buffer.readBlockPos(), buffer.readUUID(), buffer.readUUID(), buffer.readVarLong(), buffer.readBoolean());
    }
    @Override public void write(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(pos); buffer.writeUUID(tableId); buffer.writeUUID(incarnation);
        buffer.writeVarLong(decision);
        buffer.writeBoolean(presented);
    }
    @Override public ResourceLocation id() { return TYPE; }
}
