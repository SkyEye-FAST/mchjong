package top.skyeyefast.mchjong.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RoomSeating;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.network.TableSeatPayload;
import top.skyeyefast.mchjong.network.RiichiViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;

/** Applies recipient snapshots and routes screen updates on the logical client's game thread. */
public final class ClientRiichiNetworking {
    private ClientRiichiNetworking() {}

    public static void receive(RiichiViewPayload payload) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || !(client.level.getBlockEntity(payload.pos()) instanceof MahjongTableBlockEntity table)) return;
        var room = payload.room();
        RiichiView view = payload.view().isEmpty() ? null : TableNetworking.JSON.fromJson(payload.view(), RiichiView.class);
        if (room == null || payload.variant() != MahjongVariant.RIICHI || room.variant() != payload.variant() || payload.settings() == null
            || (room.lifecycle() == TableSession.Lifecycle.LOBBY) != (view == null)
            || view != null && (view.rules() == null || view.seats().size() != view.rules().players()
                || view.viewerSeat() < -1 || view.viewerSeat() >= view.rules().players())) return;
        var previousRoom = table.clientRoom();
        if (!table.acceptClientState(room, new RiichiClientDefinition.Snapshot(view, payload.settings()))) return;
        table.acceptRedOptions(payload.redOptions());
        table.acceptBotService(payload.botService());
        table.acceptWorldPolicy(payload.world());
        boolean assigned = room.seating() == RoomSeating.Stage.POSITIONING
            && (previousRoom == null || !previousRoom.tableId().equals(room.tableId())
                || previousRoom.seating() != RoomSeating.Stage.POSITIONING);
        requestAssignedSeat(client, payload, room, assigned);
        RiichiAudio.accept(table, view);
        if (view == null) RiichiAnimation.of(table).acceptLobby(room.tableId(), room.viewerSeat(), Util.getMillis());
        else RiichiAnimation.of(table).accept(view, Util.getMillis());
        if (payload.leaveDecision()) {
            if (!(client.gui.screen() instanceof TableLeaveScreen leave && leave.matches(payload.pos(), room.tableId())))
                client.gui.setScreen(new TableLeaveScreen(payload.pos(), room.tableId(), room.decision()));
            return;
        }
        if (client.gui.screen() instanceof TableLeaveScreen leave && leave.matches(payload.pos(), room.tableId()))
            client.gui.setScreen(null);
        var definition = ClientVariantDefinitions.get(room.variant());
        var root = TableChildScreen.root(client.gui.screen());
        var activeTable = RiichiTableScreen.active(root);
        var lobby = root instanceof RiichiLobbyScreen screen && screen.tablePos().equals(payload.pos()) ? screen : null;
        var results = root instanceof RiichiResultsScreen screen && screen.tablePos().equals(payload.pos()) ? screen : null;
        var rules = TableChildScreen.find(client.gui.screen(), RiichiRulesScreen.class);
        var activeRules = rules != null && payload.pos().equals(rules.tablePos()) ? rules : null;
        boolean tableShowing = activeTable != null && activeTable.tablePos().equals(payload.pos());
        boolean showing = tableShowing || lobby != null || results != null || activeRules != null;
        if (!room.lobby() && room.viewerSeat() < 0) {
            if (showing) client.gui.setScreen(null);
            return;
        }
        if (previousRoom != null && previousRoom.viewerSeat() >= 0 && room.viewerSeat() < 0 && room.lobby() && showing) {
            client.gui.setScreen(null);
            return;
        }
        if (!payload.open() && payload.controlReply() && activeRules != null) {
            activeRules.receivedReply();
            return;
        }
        if (view == null) {
            if (!payload.open() && client.gui.screen() instanceof TableClockScreen clock && clock.showing(payload.pos(), definition)) return;
            if (payload.open() || showing || ClientVariantDefinitions.otherLobbyShowing(client.gui.screen(), payload.pos(), room.variant())) {
                if (lobby != null) lobby.receivedView();
                else client.gui.setScreen(definition.lobbyScreen(payload.pos()));
            }
            return;
        }
        if (!payload.open() && !showing) return;
        if (TableResults.available(view)) {
            if (results != null) results.receivedView();
            else client.gui.setScreen(new RiichiResultsScreen(payload.pos(), tableShowing && activeTable.immersive()));
        } else if (tableShowing) {
            activeTable.receivedView();
            if (payload.controlReply()) activeTable.receivedControlReply();
        } else {
            boolean immersive = results != null && results.immersive();
            var screen = definition.tableScreen(payload.pos(), immersive);
            client.gui.setScreen(screen);
            if (!immersive && results == null && screen instanceof TableScreen tableScreen) tableScreen.resetView();
        }
    }

    private static void requestAssignedSeat(Minecraft client, RiichiViewPayload payload,
                                             top.skyeyefast.mchjong.engine.TableRoomView room, boolean assigned) {
        if (!TableSettings.get().autoSeat || room.viewerSeat() < 0 || client.player == null || client.getConnection() == null) return;
        if (!assigned && !payload.open()) return;
        if (client.player.getVehicle() instanceof SeatEntity seat
            && seat.tablePos().equals(payload.pos()) && seat.seat() == room.viewerSeat()) return;
        client.getConnection().send(PayloadPackets.serverbound(new TableSeatPayload(payload.pos(), room.tableId())));
    }
}
