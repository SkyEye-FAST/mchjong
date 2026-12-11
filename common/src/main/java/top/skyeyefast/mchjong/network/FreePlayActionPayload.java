package top.skyeyefast.mchjong.network;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import top.skyeyefast.mchjong.engine.FreePlayAction;
import top.skyeyefast.mchjong.world.MahjongContent;

/** A physical table action or proposal vote sent from a seated client on a free play table. */
public record FreePlayActionPayload(BlockPos pos, UUID tableId, UUID incarnation, long sequence,
                                    FreePlayAction.Type actionType, List<Integer> arguments) implements CustomPacketPayload {
    public static final int MAX_ARGUMENTS = 4;

    public FreePlayActionPayload {
        pos = Objects.requireNonNull(pos).immutable();
        Objects.requireNonNull(tableId);
        Objects.requireNonNull(incarnation);
        Objects.requireNonNull(actionType);
        arguments = List.copyOf(Objects.requireNonNull(arguments));
        if (sequence < 0) throw new IllegalArgumentException("Invalid free play action sequence: " + sequence);
        if (arguments.size() > MAX_ARGUMENTS)
            throw new IllegalArgumentException("Too many free play action arguments: " + arguments.size());
    }

    public FreePlayAction action() { return new FreePlayAction(actionType, arguments); }

    public static final Type<FreePlayActionPayload> TYPE = new Type<>(MahjongContent.id("free_play_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FreePlayActionPayload> CODEC = new StreamCodec<>() {
        @Override public FreePlayActionPayload decode(RegistryFriendlyByteBuf buffer) {
            var pos = buffer.readBlockPos();
            var tableId = buffer.readUUID();
            var incarnation = buffer.readUUID();
            long sequence = buffer.readVarLong();
            int ordinal = buffer.readVarInt();
            var types = FreePlayAction.Type.values();
            if (ordinal < 0 || ordinal >= types.length)
                throw new IllegalArgumentException("Unknown free play action type: " + ordinal);
            int count = buffer.readVarInt();
            if (count < 0 || count > MAX_ARGUMENTS)
                throw new IllegalArgumentException("Invalid free play action argument count: " + count);
            var arguments = new ArrayList<Integer>(count);
            for (int i = 0; i < count; i++) arguments.add(buffer.readVarInt());
            return TablePayloadCodecs.requireEnd(buffer,
                new FreePlayActionPayload(pos, tableId, incarnation, sequence, types[ordinal], arguments));
        }

        @Override public void encode(RegistryFriendlyByteBuf buffer, FreePlayActionPayload value) {
            buffer.writeBlockPos(value.pos());
            buffer.writeUUID(value.tableId());
            buffer.writeUUID(value.incarnation());
            buffer.writeVarLong(value.sequence());
            buffer.writeVarInt(value.actionType().ordinal());
            buffer.writeVarInt(value.arguments().size());
            for (int argument : value.arguments()) buffer.writeVarInt(argument);
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
