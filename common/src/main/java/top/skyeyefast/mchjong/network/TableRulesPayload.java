package top.skyeyefast.mchjong.network;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableRules;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.platform.ResourceIds;
import top.skyeyefast.mchjong.world.MahjongContent;

@VariantApi
public record TableRulesPayload(BlockPos pos, UUID tableId, UUID incarnation, long decision, Proposal proposal)
    implements MahjongPayload {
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

    public static final ResourceLocation TYPE = ResourceIds.of(MahjongContent.MOD_ID, "table_rules");

    public static TableRulesPayload decode(FriendlyByteBuf buffer) {
        var pos = buffer.readBlockPos();
        var tableId = buffer.readUUID();
        var incarnation = buffer.readUUID();
        long decision = buffer.readVarLong();
        var variant = TablePayloadVariants.get(TablePayloadCodecs.readVariant(buffer));
        var proposal = variant.readRules(buffer);
        return TablePayloadCodecs.requireEnd(buffer, new TableRulesPayload(pos, tableId, incarnation, decision, proposal));
    }

    @Override public void write(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(pos());
        buffer.writeUUID(tableId());
        buffer.writeUUID(incarnation());
        buffer.writeVarLong(decision());
        TablePayloadCodecs.writeVariant(buffer, variant());
        TablePayloadVariants.get(variant()).writeRules(buffer, proposal());
    }

    @Override public ResourceLocation id() { return TYPE; }
}
