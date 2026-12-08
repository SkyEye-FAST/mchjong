package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.ExternalBot;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.PlayerHandVisibility;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.RiichiReplay;
import top.skyeyefast.mchjong.engine.RiichiRoomSettings;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.YakuCatalog;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.network.RiichiControlPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class RiichiClientDefinition implements ClientVariantDefinition {
    record Snapshot(RiichiView view, RiichiRoomSettings settings) implements ClientTableState.Snapshot {
        @Override public TimeControl timeControl() { return settings.timeControl(); }
        @Override public List<ExternalBot> externalBots() { return settings.externalBots(); }
        @Override public ClientTableState.ViewRevision viewRevision() {
            return view == null ? null : new ClientTableState.ViewRevision(MahjongVariant.RIICHI, view.tableId(), view.revision());
        }
    }

    static Snapshot state(MahjongTableBlockEntity table) {
        return table == null || table.clientState() == null ? null : table.clientState().snapshot(Snapshot.class);
    }

    static RiichiView view(MahjongTableBlockEntity table) {
        var state = state(table);
        return state == null ? null : state.view();
    }

    static RiichiRoomSettings settings(MahjongTableBlockEntity table) {
        var state = state(table);
        return state == null ? null : state.settings();
    }

    @Override public MahjongVariant variant() { return MahjongVariant.RIICHI; }
    @Override public Screen tableScreen(BlockPos pos, boolean immersive) { return new RiichiTableScreen(pos, immersive); }
    @Override public Screen lobbyScreen(BlockPos pos) { return new RiichiLobbyScreen(pos); }
    @Override public boolean lobbyShowing(Screen root, BlockPos pos) {
        return root instanceof RiichiLobbyScreen lobby && lobby.tablePos().equals(pos);
    }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        var settings = settings(table);
        if (settings == null) return List.of();
        var rules = settings.rules();
        var reason = handDisplayEditReason(room);
        var openHandsDescription = Component.translatable("settings.mchjong.open_hands.description");
        if (reason != null) openHandsDescription.append("\n").append(reason);
        var visibility = PlayerHandVisibility.values();
        List<Component> names = Arrays.stream(visibility).<Component>map(value -> Component.translatable(
            "settings.mchjong.hand_visibility." + value.name().toLowerCase(Locale.ROOT))).toList();
        return List.of(new RoomLobby.Option(Component.translatable("rules.mchjong.title"),
                Component.translatable("rules.mchjong.summary", Component.translatable(rules.preset().presetKey()),
                    rules.players(), Component.translatable("rules.mchjong.option.match_length." + rules.matchLength())), null, true, null,
                () -> Minecraft.getInstance().setScreen(new RiichiRulesScreen(parent, room, settings))),
            RoomLobby.Option.choice(Component.translatable("settings.mchjong.hand_visibility.label"), names,
                settings.playerHandVisibility().ordinal(), reason == null, reason, index -> {
                    var current = table.clientRoom();
                    var connection = Minecraft.getInstance().getConnection();
                    if (connection != null && handDisplayEditReason(current) == null)
                        connection.send(top.skyeyefast.mchjong.network.PayloadPackets.serverbound(
                            new top.skyeyefast.mchjong.network.RiichiVisibilityPayload(
                                table.getBlockPos(), current.tableId(), current.decision(), visibility[index])));
                }),
            new RoomLobby.Option(Component.translatable("settings.mchjong.open_hands"), Component.empty(), settings.openHands(),
                reason == null, openHandsDescription, () -> {
                    var connection = Minecraft.getInstance().getConnection();
                    if (connection != null)
                        connection.send(top.skyeyefast.mchjong.network.PayloadPackets.serverbound(
                            new RiichiControlPayload(table.getBlockPos(), room.tableId(),
                                RiichiControlPayload.Operation.OPEN_HANDS, room.decision(), !settings.openHands())));
                }));
    }

    private static Component handDisplayEditReason(TableRoomView room) {
        if (Minecraft.getInstance().getConnection() == null) return Component.translatable("rules.mchjong.disconnected");
        if (room == null || !room.lobby() || room.exitVote() != null) return Component.translatable("rules.mchjong.phase_locked");
        return RoomLobby.host(room) ? null : Component.translatable("rules.mchjong.host_only");
    }

    @Override public Component presetSubtitle(Screen parent, MahjongTableBlockEntity table) {
        var settings = settings(table);
        if (settings == null) return Component.empty();
        var rules = settings.rules();
        return Component.translatable("ui.mchjong.annotation", Component.translatable(rules.preset().presetKey()),
            Component.translatable("ui.mchjong.players." + rules.players()));
    }

    @Override public void renderWorld(MahjongTableBlockEntity table, PoseStack pose, MultiBufferSource buffers, int light) {
        var view = view(table);
        if (view != null) RiichiWorldRenderer.render(table, view, pose, buffers, light);
    }

    @Override public TileDimensions tileDimensions() { return TileDimensions.SMALL; }
    @Override public MeldLayout meldLayout(Meld meld, int owner, boolean reveal) { return MeldLayout.of(meld, owner); }
    @Override public boolean usesChinesePublicArea() { return false; }

    @Override public Component replayTitle(ReplayMatch.Header match) {
        return Component.translatable(match.rules(RiichiRules.class).translationKey());
    }
    @Override public Component replayRoundLabel(ReplayMatch match, int index) {
        var hand = match.payload(RiichiReplay.class).hands().get(index);
        int players = match.participants().size();
        return Component.translatable("ui.mchjong.round", Component.translatable("wind.mchjong."
            + new String[]{"east", "south", "west", "north"}[Math.min(3, hand.round() / players)]),
            hand.round() % players + 1, hand.honba());
    }
    @Override public ReplayPresentation replay(ReplayMatch match, int index) { return ReplayPresentation.riichi(match, index); }
    @Override public int replayArtwork(int tile) { return TileMesh.face(tile); }

    @Override public Component statisticsName(int players) { return Component.translatable("profile.mchjong.riichi_players", players); }
    @Override public Component selfDraw() { return Component.translatable("result.mchjong.tsumo"); }
    @Override public Component discardWin() { return Component.translatable("result.mchjong.ron"); }
    @Override public boolean showsRiichiRate() { return true; }
    @Override public Component pattern(String id) {
        String prefix = "mchjong:riichi/";
        return Component.translatable(id.startsWith(prefix) ? "yaku.mchjong." + id.substring(prefix.length())
            : YakuCatalog.translationKey(id));
    }
    @Override public Component bestWin(MatchSummary.BestWin best) {
        return best.yakuman() > 0 ? Component.translatable("ui.mchjong.yakuman", best.yakuman())
            : Component.translatable("ui.mchjong.han_fu", best.han(), best.fu());
    }
    @Override public String ruleHelpAwardPrefix(String entry) { return entry.startsWith("riichi_yaku") ? "yaku.mchjong." : null; }
}
