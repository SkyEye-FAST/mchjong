package top.skyeyefast.mchjong.network;

import java.util.Map;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;

/** Registers each variant that uses the shared table view and rules packets. */
public final class TablePayloadVariants {
    private static final Map<MahjongVariant, Variant> VARIANTS = Map.of(
        MahjongVariant.MCR, new McrTablePayloads(),
        MahjongVariant.SICHUAN, new SichuanTablePayloads(),
        MahjongVariant.TAIWAN, new TaiwanTablePayloads()
    );

    private TablePayloadVariants() {}

    static Variant get(MahjongVariant variant) {
        var codec = VARIANTS.get(variant);
        if (codec == null) throw new IllegalArgumentException("Unsupported table payload variant: " + variant);
        return codec;
    }

    public static TableViewPayload.Body project(TableSession session, UUID viewer) {
        return get(session.variant()).project(session, viewer);
    }

    /** Called by the client receiver on the game thread. */
    public static void receive(TableViewPayload payload) {
        get(payload.variant()).receive(payload);
    }

    interface Variant {
        TableViewPayload.Body project(TableSession session, UUID viewer);
        TableViewPayload.Body readView(FriendlyByteBuf buffer);
        void writeView(FriendlyByteBuf buffer, TableViewPayload.Body body);
        void receive(TableViewPayload payload);

        default TableRulesPayload.Proposal readRules(FriendlyByteBuf buffer) {
            throw new IllegalArgumentException("This variant has no table rules payload");
        }

        default void writeRules(FriendlyByteBuf buffer, TableRulesPayload.Proposal proposal) {
            throw new IllegalArgumentException("This variant has no table rules payload");
        }
    }
}
