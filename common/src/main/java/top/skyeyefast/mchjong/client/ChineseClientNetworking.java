package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.TableSession;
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
        var ordered = controls != null && model != null
            ? ChineseHandOrder.of(table).apply(model, room.tableId(), room.incarnation(), controls.handNumber())
            : model;
        boolean opening = controls != null && sameRoom && previousRoom.lobby();
        var animation = TableAnimation.of(table);
        animation.accept(ordered == null ? null : ordered.board(), ordered == null ? List.of() : animation.world(ordered),
            room.tableId(), room.incarnation(), controls == null ? room.revision() : controls.revision(),
            controls == null ? 0 : controls.handNumber(), opening,
            table.automatic() && ordered != null && ordered.handling().state() == null, room.dealTicks(), Util.getMillis(), false);
        if (controls == null || !sameRoom) {
            TableAudio.clearSpeech(pos);
        } else {
            var prior = previous == null ? null : previous.controls();
            if (prior == null && previousRoom.lobby() || prior != null && prior.handNumber() != controls.handNumber()) {
                TableAudio.clearSpeech(pos);
                TableAudio.opening(pos, table.automatic());
            } else if (prior != null) {
                var effects = controls.effectsSince(prior);
                for (String effect : effects)
                    TableAudio.effect(effect, effect.equals("score_reveal") ? null : pos, 0);
                boolean hearVoices = TableAudio.canHearVoices(pos);
                if (hearVoices) {
                    enqueueMeldVoices(pos, room, previous.model(), model);
                    if (controls instanceof SichuanTableControls next && prior instanceof SichuanTableControls old) {
                        var oldWins = old.view().game().winners();
                        var newWins = next.view().game().winners();
                        for (int i = oldWins.size(); i < newWins.size(); i++) {
                            var win = newWins.get(i);
                            TableAudio.enqueueVoice(pos, room.viewerSeat(), win.seat(),
                                room.seats().get(win.seat()).participant().name(), win.selfDraw() ? "tsumo" : "ron", 0);
                        }
                        if (!prior.ended() && controls.ended() && effects.contains("draw_end"))
                            TableAudio.enqueueVoice(pos, room.viewerSeat(), -1, null, "draw_end", 0);
                    } else if (!prior.ended() && controls.ended()) {
                        if (effects.contains("tsumo") || effects.contains("ron")) {
                            String voice = effects.contains("tsumo") ? "tsumo" : "ron";
                            var wins = controls.result(room).wins();
                            if (wins.isEmpty()) TableAudio.enqueueVoice(pos, room.viewerSeat(), -1, null, voice, 0);
                            else for (var win : wins) {
                                TableAudio.enqueueVoice(pos, room.viewerSeat(), win.seat(),
                                    room.seats().get(win.seat()).participant().name(), voice, 0);
                            }
                        } else if (effects.contains("draw_end")) {
                            TableAudio.enqueueVoice(pos, room.viewerSeat(), -1, null, "draw_end", 0);
                        }
                    }
                }
                if (room.lifecycle() == TableSession.Lifecycle.FINISHED
                    && previousRoom.lifecycle() != TableSession.Lifecycle.FINISHED) {
                    TableAudio.effect("match_end", null, 0);
                    if (hearVoices) TableAudio.enqueueVoice(pos, room.viewerSeat(), -1, null, "match_end", 0);
                }
            }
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

    private static void enqueueMeldVoices(net.minecraft.core.BlockPos pos, top.skyeyefast.mchjong.engine.TableRoomView room,
                                          ChineseTableModel previousModel, ChineseTableModel model) {
        if (previousModel == null || previousModel.board() == null || model == null || model.board() == null) return;
        var priorBoard = previousModel.board();
        var board = model.board();
        if (priorBoard.seats().size() != board.seats().size() || priorBoard.viewerSeat() != board.viewerSeat()) return;
        for (int seat = 0; seat < board.seats().size(); seat++) {
            var oldMelds = priorBoard.seats().get(seat).melds();
            var newMelds = board.seats().get(seat).melds();
            String name = room.seats().get(seat).participant().name();
            for (int i = 0; i < newMelds.size(); i++) {
                var meld = newMelds.get(i);
                if (i >= oldMelds.size() || meld.type() != oldMelds.get(i).type()) {
                    String voice = switch (meld.type()) {
                        case SEQUENCE -> "chi";
                        case TRIPLET -> "pon";
                        case OPEN_QUAD, CONCEALED_QUAD, ADDED_QUAD -> "kan";
                    };
                    TableAudio.enqueueVoice(pos, room.viewerSeat(), seat, name, voice, 0);
                }
            }
        }
    }
}
