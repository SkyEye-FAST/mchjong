package top.skyeyefast.mchjong.network;

import java.util.Map;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import top.skyeyefast.mchjong.client.ClientVariantDefinitions;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;

/** Registers each variant that uses the shared table view and rules packets. */
public final class TablePayloadVariants {
    private static final Map<MahjongVariant, Variant> VARIANTS = Map.of(
        MahjongVariant.MCR, new McrTablePayloads(),
        MahjongVariant.SICHUAN, new SichuanTablePayloads(),
        MahjongVariant.TAIWAN, new TaiwanTablePayloads(),
        top.skyeyefast.mchjong.engine.ZungJungDefinition.ZUNG_JUNG, new ZungJungTablePayloads()
    );

    static {
        for (var variant : MahjongVariant.values()) {
            // Riichi uses its dedicated view and rules packets.
            if (variant != MahjongVariant.RIICHI && !VARIANTS.containsKey(variant))
                throw new IllegalStateException("Missing table payload variant: " + variant);
        }
    }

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
        ClientVariantDefinitions.receive(payload);
    }

    interface Variant {
        TableViewPayload.Body project(TableSession session, UUID viewer);
        TableViewPayload.Body readView(RegistryFriendlyByteBuf buffer);
        void writeView(RegistryFriendlyByteBuf buffer, TableViewPayload.Body body);

        default TableRulesPayload.Proposal readRules(RegistryFriendlyByteBuf buffer) {
            throw new IllegalArgumentException("This variant has no table rules payload");
        }

        default void writeRules(RegistryFriendlyByteBuf buffer, TableRulesPayload.Proposal proposal) {
            throw new IllegalArgumentException("This variant has no table rules payload");
        }
    }
}
