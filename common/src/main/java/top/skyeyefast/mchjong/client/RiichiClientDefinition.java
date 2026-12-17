package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.Util;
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
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiReplay;
import top.skyeyefast.mchjong.engine.RiichiRoomSettings;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.RoomSeating;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.YakuCatalog;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.RiichiControlPayload;
import top.skyeyefast.mchjong.network.RiichiTablePayloads;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.network.TableSeatPayload;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;

final class RiichiClientDefinition implements ClientVariantDefinition {
    record Snapshot(UUID incarnation, RiichiView view, RiichiRoomSettings settings) implements ClientTableState.Snapshot {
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

    @Override public void receive(TableViewPayload payload) {
        Minecraft client = Minecraft.getInstance();
        var pos = payload.pos();
        if (client.level == null || !(client.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table)) return;
        if (!(payload.body() instanceof RiichiTablePayloads.View body)) return;
        var room = payload.room();
        RiichiView view = body.view().isEmpty() ? null : TableNetworking.JSON.fromJson(body.view(), RiichiView.class);
        if ((room.lifecycle() == TableSession.Lifecycle.LOBBY) != (view == null)) return;
        if (view != null && (!view.tableId().equals(room.tableId()) || view.rules() == null
            || view.seats().size() != view.rules().players()
            || view.viewerSeat() < -1 || view.viewerSeat() >= view.rules().players()
            || view.viewerSeat() != room.viewerSeat() && view.viewerSeat() != -1)) return;
        var previousRoom = table.clientRoom();
        if (!table.acceptClientState(room, new Snapshot(room.incarnation(), view, body.settings()))) return;
        table.acceptRedOptions(body.redOptions());
        table.acceptBotService(body.botService());
        table.acceptWorldPolicy(payload.world());
        boolean assigned = room.seating() == RoomSeating.Stage.POSITIONING
            && (previousRoom == null || !previousRoom.tableId().equals(room.tableId())
                || previousRoom.seating() != RoomSeating.Stage.POSITIONING);
        requestAssignedSeat(client, pos, payload.open(), room, assigned);
        RiichiAudio.accept(table, view);
        if (view == null) RiichiAnimation.of(table).acceptLobby(room.tableId(), room.viewerSeat(), Util.getMillis());
        else RiichiAnimation.of(table).accept(view, room.dealTicks(), Util.getMillis());
        if (ClientTableRouting.syncLeaveScreen(client, pos, room, payload.leaveDecision())) return;
        var root = TableChildScreen.root(client.screen);
        var activeTable = RiichiTableScreen.active(root);
        var lobby = root instanceof TableLobbyScreen screen && screen.matches(this, pos) ? screen : null;
        var results = root instanceof RiichiResultsScreen screen && screen.tablePos().equals(pos) ? screen : null;
        var rules = TableChildScreen.find(client.screen, RiichiRulesScreen.class);
        var activeRules = rules != null && pos.equals(rules.tablePos()) ? rules : null;
        boolean tableShowing = activeTable != null && activeTable.tablePos().equals(pos);
        boolean showing = tableShowing || lobby != null || results != null || activeRules != null;
        if (ClientTableRouting.closeIfViewerLeft(client, previousRoom, room, showing)) return;
        if (!payload.open() && payload.controlReply() && activeRules != null) {
            activeRules.receivedView(true);
            return;
        }
        if (view == null) {
            ClientTableRouting.syncLobbyScreen(client, this, pos, lobby, payload.open(), showing);
            return;
        }
        if (!payload.open() && !showing) return;
        if (TableResults.available(view)) {
            if (results != null) results.receivedView();
            else client.setScreen(new RiichiResultsScreen(pos, tableShowing && activeTable.immersive()));
        } else if (tableShowing) {
            activeTable.receivedView();
            if (payload.controlReply()) activeTable.receivedControlReply();
        } else {
            boolean immersive = results != null && results.immersive();
            var screen = tableScreen(pos, immersive);
            client.setScreen(screen);
            if (!immersive && results == null && screen instanceof TableScreen tableScreen) tableScreen.resetView();
        }
    }

    private static void requestAssignedSeat(Minecraft client, BlockPos pos, boolean open,
                                            TableRoomView room, boolean assigned) {
        if (!TableSettings.get().autoSeat || room.viewerSeat() < 0 || client.player == null || client.getConnection() == null) return;
        if (!assigned && !open) return;
        if (client.player.getVehicle() instanceof SeatEntity seat
            && seat.tablePos().equals(pos) && seat.seat() == room.viewerSeat()) return;
        client.getConnection().send(PayloadPackets.serverbound(new TableSeatPayload(pos, room.tableId())));
    }
    @Override public Screen tableScreen(BlockPos pos, boolean immersive) { return new RiichiTableScreen(pos, immersive); }
    @Override public Screen lobbyScreen(BlockPos pos) { return new TableLobbyScreen(this, pos); }
    @Override public boolean lobbyShowing(Screen root, BlockPos pos) {
        return root instanceof TableLobbyScreen lobby && lobby.matches(this, pos);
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
                () -> Minecraft.getInstance().setScreen(new RiichiRulesScreen(parent, table.getBlockPos(), room, settings))),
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

    @Override public Component seatRole(MahjongTableBlockEntity table, int seat) {
        var settings = settings(table);
        return settings != null && settings.rules().preset() == RiichiPreset.WASHIZU ? washizuRole(seat) : null;
    }

    static Component washizuRole(int seat) {
        return switch (seat) {
            case 0 -> Component.translatable("washizu.mchjong.role.challenger_principal");
            case 1 -> Component.translatable("washizu.mchjong.role.challenger_partner");
            case 2 -> Component.translatable("washizu.mchjong.role.defender_principal");
            case 3 -> Component.translatable("washizu.mchjong.role.defender_partner");
            default -> null;
        };
    }

    static Component washizuTeam(RiichiView.Washizu.Team team) {
        return Component.translatable(team == RiichiView.Washizu.Team.CHALLENGER
            ? "washizu.mchjong.team.challenger" : "washizu.mchjong.team.defender");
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
        return top.skyeyefast.mchjong.text.RoundCaptions.riichi(hand.round(), match.participants().size(), hand.honba());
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
        return best.yakuman() > 0 ? TableResultState.yakumanGrade(best.yakuman())
            : Component.translatable("ui.mchjong.han_fu", best.han(), best.fu());
    }
    @Override public String ruleHelpAwardPrefix(String entry) { return entry.startsWith("riichi_yaku") ? "yaku.mchjong." : null; }
}
