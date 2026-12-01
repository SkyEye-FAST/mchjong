package top.skyeyefast.mchjong.client;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.network.TableViewPayload;

/** Client registry in lobby display order. */
public final class ClientVariantDefinitions {
    private static final List<ClientVariantDefinition> ALL = List.of(
        new RiichiClientDefinition(),
        new McrClientDefinition(),
        new SichuanClientDefinition(),
        new TaiwanClientDefinition()
    );
    private static final Map<MahjongVariant, ClientVariantDefinition> BY_VARIANT = new EnumMap<>(MahjongVariant.class);

    static {
        for (var definition : ALL) {
            if (BY_VARIANT.putIfAbsent(definition.variant(), definition) != null)
                throw new IllegalStateException("Duplicate client variant definition: " + definition.variant());
        }
        if (BY_VARIANT.size() != MahjongVariant.values().length)
            throw new IllegalStateException("Missing client variant definition");
    }

    private ClientVariantDefinitions() {}

    static List<ClientVariantDefinition> all() { return ALL; }

    static ClientVariantDefinition get(MahjongVariant variant) {
        return Objects.requireNonNull(BY_VARIANT.get(variant), "Missing client variant definition");
    }

    /** Routes a shared view packet on the client game thread. */
    public static void receive(TableViewPayload payload) {
        get(payload.variant()).receive(payload);
    }

    static boolean otherLobbyShowing(Screen screen, BlockPos pos, MahjongVariant variant) {
        var root = TableChildScreen.root(screen);
        return ALL.stream().anyMatch(definition -> definition.variant() != variant && definition.lobbyShowing(root, pos));
    }
}
