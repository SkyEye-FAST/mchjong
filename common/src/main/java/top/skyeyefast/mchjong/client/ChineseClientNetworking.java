package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Accepts recipient-safe Chinese table projections and keeps their screens in sync. */
final class ChineseClientNetworking {
    private ChineseClientNetworking() {}

    static void receive(ChineseClientDefinition definition, TableViewPayload payload) {
        var client = Minecraft.getInstance();
        var pos = payload.pos();
        if (client.level == null || !(client.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table)) return;
        var state = definition.decode(payload);
        if (state == null) return;
        var previous = definition.snapshot(table);
        var previousRoom = table.clientRoom();
        var room = payload.room();
        if (!table.acceptClientState(room, state)) return;
        table.acceptWorldPolicy(payload.world());

        var controls = state.controls();
        var model = state.model();
        boolean sameRoom = previousRoom != null && previousRoom.tableId().equals(room.tableId())
            && previousRoom.incarnation().equals(room.incarnation());
        boolean opening = controls != null && sameRoom && previousRoom.lobby();
        var animation = TableAnimation.of(table);
        animation.accept(model == null ? null : model.board(), model == null ? List.of() : animation.world(model),
            room.tableId(), room.incarnation(), controls == null ? room.revision() : controls.revision(),
            controls == null ? 0 : controls.handNumber(), opening, Util.getMillis());
        if (controls != null && sameRoom) {
            var prior = previous == null ? null : previous.controls();
            if (prior == null && previousRoom.lobby() || prior != null && prior.handNumber() != controls.handNumber())
                TableAudio.opening(pos, table.automatic());
            else if (prior != null)
                for (String effect : controls.effectsSince(prior))
                    TableAudio.effect(effect, effect.equals("score_reveal") ? null : pos, 0);
        }

        if (payload.leaveDecision()) {
            if (!(client.screen instanceof TableLeaveScreen leave && leave.matches(pos, room.tableId())))
                client.setScreen(new TableLeaveScreen(pos, room.tableId(), room.decision()));
            return;
        }
        if (client.screen instanceof TableLeaveScreen leave && leave.matches(pos, room.tableId())) client.setScreen(null);
        var root = TableChildScreen.root(client.screen);
        var active = ChineseTableScreen.active(root, definition);
        var rulesRefresh = definition.rulesRefresh(client.screen, pos);
        var lobby = root instanceof ChineseLobbyScreen screen && screen.matches(definition, pos) ? screen : null;
        var results = root instanceof ChineseResultsScreen screen && screen.matches(definition, pos) ? screen : null;
        boolean tableShowing = active != null && active.tablePos().equals(pos);
        boolean showing = tableShowing || lobby != null || results != null || rulesRefresh != null;
        if (!room.lobby() && room.viewerSeat() < 0) {
            if (showing) client.setScreen(null);
            return;
        }
        if (previousRoom != null && previousRoom.viewerSeat() >= 0 && room.viewerSeat() < 0 && room.lobby() && showing) {
            client.setScreen(null);
            return;
        }
        if (!payload.open() && rulesRefresh != null) {
            rulesRefresh.accept(payload.controlReply());
            return;
        }
        if (controls == null) {
            if (!payload.open() && client.screen instanceof TableClockScreen clock && clock.showing(pos, definition)) return;
            if (payload.open() || showing || ClientVariantDefinitions.otherLobbyShowing(client.screen, pos, payload.variant())) {
                if (lobby != null) lobby.receivedView();
                else client.setScreen(definition.lobbyScreen(pos));
            }
            return;
        }
        if (!payload.open() && !showing) return;
        if (controls.ended()) {
            if (results != null) results.receivedView();
            else client.setScreen(definition.resultsScreen(pos, active != null && active.immersive()));
        } else if (tableShowing) {
            active.receivedView();
            if (payload.controlReply()) active.receivedControlReply();
        } else client.setScreen(definition.tableScreen(pos, results != null && results.immersive()));
    }
}
