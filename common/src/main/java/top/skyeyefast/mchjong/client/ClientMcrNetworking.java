package top.skyeyefast.mchjong.client;

import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.engine.McrCodec;
import top.skyeyefast.mchjong.engine.McrGame;
import top.skyeyefast.mchjong.item.ChineseDeck;
import top.skyeyefast.mchjong.network.McrTablePayloads;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Decode the session's already-redacted projection before opening MCR screens. */
public final class ClientMcrNetworking {
    private ClientMcrNetworking() {}

    public static void receive(TableViewPayload payload, McrTablePayloads.View body) {
        var client = Minecraft.getInstance();
        if (client.level == null || !(client.level.getBlockEntity(payload.pos()) instanceof MahjongTableBlockEntity table)) return;
        var view = body.view().isEmpty() ? null : McrCodec.decodeSessionView(body.view());
        var previous = McrClientDefinition.view(table);
        var previousRoom = table.clientRoom();
        var deck = payload.deck();
        var state = new McrClientDefinition.Snapshot(view, view == null ? null : McrTableAdapter.model(view.game()),
            deck == null ? null : new ChineseDeck(ChineseDeck.Composition.WITH_FLOWERS, deck.material(), deck.back(), deck.face(), deck.backPreset()),
            payload.cloth(), body.timeControl());
        if (!table.acceptClientState(payload.room(), state)) return;
        table.acceptWorldPolicy(payload.world());
        boolean opening = view != null && previousRoom != null && previousRoom.lobby()
            && previousRoom.tableId().equals(payload.room().tableId()) && previousRoom.incarnation().equals(payload.room().incarnation());
        TableAnimation.of(table).accept(view == null ? null : state.model().board(), view == null ? java.util.List.of() : TableAnimation.world(state.model()), payload.room().tableId(), payload.room().incarnation(),
            view == null ? payload.room().revision() : view.revision(), view == null ? 0 : view.game().handNumber(), opening, net.minecraft.Util.getMillis());

        if (view != null && previousRoom != null && previousRoom.tableId().equals(payload.room().tableId())
            && previousRoom.incarnation().equals(payload.room().incarnation())) {
            if (previous == null && previousRoom.lobby()
                || previous != null && previous.game().handNumber() != view.game().handNumber())
                TableAudio.opening(payload.pos(), table.automatic());
            else if (previous != null)
                for (String effect : McrTableAdapter.between(previous.game(), view.game()))
                    TableAudio.effect(effect, effect.equals("score_reveal") ? null : payload.pos(), 0);
        }

        if (payload.leaveDecision()) {
            if (!(client.screen instanceof TableLeaveScreen leave && leave.matches(payload.pos(), payload.room().tableId())))
                client.setScreen(new TableLeaveScreen(payload.pos(), payload.room().tableId(), payload.room().decision()));
            return;
        }
        if (client.screen instanceof TableLeaveScreen leave && leave.matches(payload.pos(), payload.room().tableId()))
            client.setScreen(null);
        var rootScreen = TableChildScreen.root(client.screen);
        var definition = ClientVariantDefinitions.get(payload.variant());
        var active = McrTableScreen.active(client.screen);
        boolean showing = active != null && active.tablePos().equals(payload.pos())
            || definition.lobbyShowing(rootScreen, payload.pos())
            || rootScreen instanceof McrResultsScreen results && results.tablePos().equals(payload.pos());
        if (!payload.room().lobby() && payload.room().viewerSeat() < 0) {
            if (showing) client.setScreen(null);
            return;
        }
        if (previousRoom != null && previousRoom.viewerSeat() >= 0 && payload.room().viewerSeat() < 0
            && payload.room().lobby() && showing) { client.setScreen(null); return; }
        if (view == null) {
            if (!payload.open() && client.screen instanceof TableClockScreen clock && clock.showing(payload.pos(), definition)) return;
            if (payload.open() || showing || ClientVariantDefinitions.otherLobbyShowing(client.screen, payload.pos(), payload.variant())) {
                if (rootScreen instanceof McrLobbyScreen lobby && lobby.tablePos().equals(payload.pos())) lobby.receivedView();
                else client.setScreen(definition.lobbyScreen(payload.pos()));
            }
            return;
        }
        if (!payload.open() && !showing) return;
        boolean ended = view.game().phase() == McrGame.Phase.HAND_END || view.game().phase() == McrGame.Phase.MATCH_END;
        if (ended) {
            if (rootScreen instanceof McrResultsScreen results && results.tablePos().equals(payload.pos())) results.receivedView();
            else client.setScreen(new McrResultsScreen(payload.pos(), active != null && active.immersive()));
        } else if (active != null && active.tablePos().equals(payload.pos())) {
            active.receivedView();
            if (payload.controlReply()) active.receivedControlReply();
        }
        else if (rootScreen instanceof McrResultsScreen results && results.tablePos().equals(payload.pos())) {
            client.setScreen(definition.tableScreen(payload.pos(), results.immersive()));
        } else client.setScreen(definition.tableScreen(payload.pos(), false));
    }
}
