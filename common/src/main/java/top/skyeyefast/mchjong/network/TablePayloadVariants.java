package top.skyeyefast.mchjong.network;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.client.ClientVariantDefinitions;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.text.RoundCaptions;

/** Registers each variant that uses the shared table view and rules packets. */
public final class TablePayloadVariants {
    private static final Map<MahjongVariant, Variant> VARIANTS = new LinkedHashMap<>();
    private static boolean frozen;
    private static boolean complete;

    static {
        register(MahjongVariant.MCR, new McrTablePayloads());
        register(MahjongVariant.SICHUAN, new SichuanTablePayloads());
        register(MahjongVariant.TAIWAN, new TaiwanTablePayloads());
        register(top.skyeyefast.mchjong.engine.HongKongDefinition.HONG_KONG, new HongKongTablePayloads());
        register(top.skyeyefast.mchjong.engine.ZungJungDefinition.ZUNG_JUNG, new ZungJungTablePayloads());
        register(top.skyeyefast.mchjong.engine.FreePlayDefinition.FREE_PLAY, new FreePlayTablePayloads());
    }

    private TablePayloadVariants() {}

    /** Adds a payload variant during loader initialization, before the first lookup. */
    @VariantApi
    public static synchronized void register(MahjongVariant variant, Variant codec) {
        if (frozen) throw new IllegalStateException("Table payload variants are frozen");
        Objects.requireNonNull(variant, "Missing table payload variant identity");
        if (variant == MahjongVariant.RIICHI || VARIANTS.putIfAbsent(variant, Objects.requireNonNull(codec)) != null)
            throw new IllegalStateException("Duplicate table payload variant: " + variant);
    }

    private static void freeze() {
        if (complete) return;
        frozen = true;
        for (var variant : MahjongVariant.values()) {
            // Riichi uses its dedicated view and rules packets.
            if (variant != MahjongVariant.RIICHI && !VARIANTS.containsKey(variant))
                throw new IllegalStateException("Missing table payload variant: " + variant);
        }
        complete = true;
    }

    static synchronized Variant get(MahjongVariant variant) {
        freeze();
        var codec = VARIANTS.get(variant);
        if (codec == null) throw new IllegalArgumentException("Unsupported table payload variant: " + variant);
        return codec;
    }

    public static TableViewPayload.Body project(TableSession session, UUID viewer) {
        return get(session.variant()).project(session, viewer);
    }

    public static Component roundCaption(TableSession session) {
        if (session instanceof RiichiSession riichi) {
            var view = riichi.view(null);
            return view == null ? null : RoundCaptions.riichi(view);
        }
        return get(session.variant()).roundCaption(session);
    }

    /** Called by the client receiver on the game thread. */
    public static void receive(TableViewPayload payload) {
        if (!payload.ignored()) ClientVariantDefinitions.receive(payload);
    }

    @VariantApi
    public interface Variant {
        TableViewPayload.Body project(TableSession session, UUID viewer);
        TableViewPayload.Body readView(RegistryFriendlyByteBuf buffer);
        void writeView(RegistryFriendlyByteBuf buffer, TableViewPayload.Body body);

        /** Spectator-visible round caption for the session's current hand, or {@code null} when none applies. */
        default Component roundCaption(TableSession session) {
            return null;
        }

        default TableRulesPayload.Proposal readRules(RegistryFriendlyByteBuf buffer) {
            throw new IllegalArgumentException("This variant has no table rules payload");
        }

        default void writeRules(RegistryFriendlyByteBuf buffer, TableRulesPayload.Proposal proposal) {
            throw new IllegalArgumentException("This variant has no table rules payload");
        }
    }
}
