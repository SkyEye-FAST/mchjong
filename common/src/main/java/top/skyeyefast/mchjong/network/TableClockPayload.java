package top.skyeyefast.mchjong.network;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.world.MahjongContent;

public record TableClockPayload(BlockPos pos, UUID tableId, UUID incarnation, long decision,
                                MahjongVariant variant, TimeControl control) implements CustomPacketPayload {
    public TableClockPayload {
        pos = Objects.requireNonNull(pos).immutable();
        Objects.requireNonNull(tableId);
        Objects.requireNonNull(incarnation);
        Objects.requireNonNull(variant);
        Objects.requireNonNull(control);
        if (decision < 1) throw new IllegalArgumentException("Invalid room decision");
    }

    public static final Type<TableClockPayload> TYPE = new Type<>(MahjongContent.id("table_clock"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableClockPayload> CODEC = new StreamCodec<>() {
        @Override public TableClockPayload decode(RegistryFriendlyByteBuf buffer) {
            var payload = new TableClockPayload(buffer.readBlockPos(), buffer.readUUID(), buffer.readUUID(),
                buffer.readVarLong(), TablePayloadCodecs.readVariant(buffer), TablePayloadCodecs.readClock(buffer));
            return TablePayloadCodecs.requireEnd(buffer, payload);
        }

        @Override public void encode(RegistryFriendlyByteBuf buffer, TableClockPayload value) {
            buffer.writeBlockPos(value.pos());
            buffer.writeUUID(value.tableId());
            buffer.writeUUID(value.incarnation());
            buffer.writeVarLong(value.decision());
            TablePayloadCodecs.writeVariant(buffer, value.variant());
            TablePayloadCodecs.writeClock(buffer, value.control());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
