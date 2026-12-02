package top.skyeyefast.mchjong.client;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.network.TableViewPayload;

/** Client registry in lobby display order. */
public final class ClientVariantDefinitions {
    private static final Map<MahjongVariant, ClientVariantDefinition> BY_VARIANT = new LinkedHashMap<>();
    private static List<ClientVariantDefinition> definitions;
    private static boolean frozen;

    static {
        register(new RiichiClientDefinition());
        register(new McrClientDefinition());
        register(new SichuanClientDefinition());
        register(new TaiwanClientDefinition());
        register(new ZungJungClientDefinition());
    }

    private ClientVariantDefinitions() {}

    /** Adds a client definition during loader initialization, before the first registry read. */
    public static synchronized void register(ClientVariantDefinition definition) {
        if (frozen) throw new IllegalStateException("Client variant definitions are frozen");
        var variant = Objects.requireNonNull(definition.variant(), "Missing client variant identity");
        if (BY_VARIANT.putIfAbsent(variant, definition) != null)
            throw new IllegalStateException("Duplicate client variant definition: " + variant);
    }

    private static void freeze() {
        if (definitions != null) return;
        frozen = true;
        for (var variant : MahjongVariant.values())
            if (!BY_VARIANT.containsKey(variant)) throw new IllegalStateException("Missing client variant definition: " + variant);
        definitions = List.copyOf(BY_VARIANT.values());
    }

    static synchronized List<ClientVariantDefinition> all() { freeze(); return definitions; }

    static synchronized ClientVariantDefinition get(MahjongVariant variant) {
        freeze();
        return Objects.requireNonNull(BY_VARIANT.get(variant), "Missing client variant definition");
    }

    /** Routes a shared view packet on the client game thread. */
    public static void receive(TableViewPayload payload) {
        get(payload.variant()).receive(payload);
    }

    static boolean otherLobbyShowing(Screen screen, BlockPos pos, MahjongVariant variant) {
        var root = TableChildScreen.root(screen);
        return all().stream().anyMatch(definition -> definition.variant() != variant && definition.lobbyShowing(root, pos));
    }
}
