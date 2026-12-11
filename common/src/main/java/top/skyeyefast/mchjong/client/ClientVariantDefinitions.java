package top.skyeyefast.mchjong.client;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.network.VariantListPayload;

/** Client registry in lobby display order. */
public final class ClientVariantDefinitions {
    private static final Map<MahjongVariant, ClientVariantDefinition> BY_VARIANT = new LinkedHashMap<>();
    private static final Map<Connection, Set<String>> SERVER_VARIANTS = new WeakHashMap<>();
    private static List<ClientVariantDefinition> definitions;
    private static boolean frozen;

    static {
        register(new RiichiClientDefinition());
        register(new McrClientDefinition());
        register(new SichuanClientDefinition());
        register(new TaiwanClientDefinition());
        register(new HongKongClientDefinition());
        register(new ZungJungClientDefinition());
        register(new FreePlayClientDefinition());
    }

    private ClientVariantDefinitions() {}

    /** Adds a client definition during loader initialization, before the first registry read. */
    @VariantApi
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

    static List<ClientVariantDefinition> available() {
        var listener = Minecraft.getInstance().getConnection();
        var names = listener == null ? null : SERVER_VARIANTS.get(listener.getConnection());
        return names == null ? all() : all().stream().filter(definition -> names.contains(definition.variant().name())).toList();
    }

    static boolean advertised(MahjongVariant variant) {
        var listener = Minecraft.getInstance().getConnection();
        var names = listener == null ? null : SERVER_VARIANTS.get(listener.getConnection());
        return names == null || names.contains(variant.name());
    }

    static synchronized ClientVariantDefinition get(MahjongVariant variant) {
        freeze();
        return Objects.requireNonNull(BY_VARIANT.get(variant), "Missing client variant definition");
    }

    /** Routes a shared view packet on the client game thread. */
    public static void receive(TableViewPayload payload) {
        get(payload.variant()).receive(payload);
    }

    /** Checks the joining server's requirements and records its variants for the lobby and statistics tabs. */
    public static void receive(VariantListPayload payload, Connection connection) {
        var localNames = all().stream().map(definition -> definition.variant().name()).collect(java.util.stream.Collectors.toSet());
        var missing = payload.names().stream().filter(name -> !localNames.contains(name)).toList();
        if (missing.isEmpty()) SERVER_VARIANTS.put(connection, Set.copyOf(payload.names()));
        else connection.disconnect(Component.translatable("disconnect.mchjong.missing_variants", String.join(", ", missing)));
    }

    static boolean otherLobbyShowing(Screen screen, BlockPos pos, MahjongVariant variant) {
        var root = TableChildScreen.root(screen);
        return all().stream().anyMatch(definition -> definition.variant() != variant && definition.lobbyShowing(root, pos));
    }
}
