package top.skyeyefast.mchjong.network;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableRules;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.world.MahjongContent;

@VariantApi
public record TableRulesPayload(BlockPos pos, UUID tableId, UUID incarnation, long decision, Proposal proposal)
    implements CustomPacketPayload {
    public interface Proposal {
        MahjongVariant variant();
        /** Resolves server-owned definitions after the server has identified the room. */
        TableRules resolve();
    }

    public TableRulesPayload {
        pos = Objects.requireNonNull(pos).immutable();
        Objects.requireNonNull(tableId);
        Objects.requireNonNull(incarnation);
        Objects.requireNonNull(proposal);
        if (decision < 1) throw new IllegalArgumentException("Invalid room decision");
    }

    public MahjongVariant variant() { return proposal.variant(); }

    public static final Type<TableRulesPayload> TYPE = new Type<>(MahjongContent.id("table_rules"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableRulesPayload> CODEC = new StreamCodec<>() {
        @Override public TableRulesPayload decode(RegistryFriendlyByteBuf buffer) {
            var pos = buffer.readBlockPos();
            var tableId = buffer.readUUID();
            var incarnation = buffer.readUUID();
            long decision = buffer.readVarLong();
            var variant = TablePayloadVariants.get(TablePayloadCodecs.readVariant(buffer));
            var proposal = variant.readRules(buffer);
            return TablePayloadCodecs.requireEnd(buffer, new TableRulesPayload(pos, tableId, incarnation, decision, proposal));
        }

        @Override public void encode(RegistryFriendlyByteBuf buffer, TableRulesPayload value) {
            buffer.writeBlockPos(value.pos());
            buffer.writeUUID(value.tableId());
            buffer.writeUUID(value.incarnation());
            buffer.writeVarLong(value.decision());
            TablePayloadCodecs.writeVariant(buffer, value.variant());
            TablePayloadVariants.get(value.variant()).writeRules(buffer, value.proposal());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
