package top.skyeyefast.mchjong.network;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.platform.ResourceIds;
import top.skyeyefast.mchjong.world.MahjongContent;

public record TableClockPayload(BlockPos pos, UUID tableId, UUID incarnation, long decision,
                                MahjongVariant variant, TimeControl control) implements MahjongPayload {
    public TableClockPayload {
        pos = Objects.requireNonNull(pos).immutable();
        Objects.requireNonNull(tableId);
        Objects.requireNonNull(incarnation);
        Objects.requireNonNull(variant);
        Objects.requireNonNull(control);
        if (decision < 1) throw new IllegalArgumentException("Invalid room decision");
    }

    public static final ResourceLocation TYPE = ResourceIds.of(MahjongContent.MOD_ID, "table_clock");

    public static TableClockPayload decode(FriendlyByteBuf buffer) {
        var payload = new TableClockPayload(buffer.readBlockPos(), buffer.readUUID(), buffer.readUUID(),
            buffer.readVarLong(), TablePayloadCodecs.readVariant(buffer), TablePayloadCodecs.readClock(buffer));
        return TablePayloadCodecs.requireEnd(buffer, payload);
    }

    @Override public void write(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(pos());
        buffer.writeUUID(tableId());
        buffer.writeUUID(incarnation());
        buffer.writeVarLong(decision());
        TablePayloadCodecs.writeVariant(buffer, variant());
        TablePayloadCodecs.writeClock(buffer, control());
    }

    @Override public ResourceLocation id() { return TYPE; }
}
