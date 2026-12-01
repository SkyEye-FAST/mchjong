package top.skyeyefast.mchjong.client;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.McrGame;
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.NextHandPayload;

/** Rule-specific synchronization for the shared settlement interface. */
public final class McrResultsScreen extends TableResultsScreen {
    public McrResultsScreen(BlockPos pos) { this(pos, false); }
    public McrResultsScreen(BlockPos pos, boolean immersive) {
        super(pos, immersive, Component.translatable("mcr.mchjong.results"));
    }
    private McrSession.View view() { return McrClientDefinition.view(table()); }
    @Override protected boolean resultCleared() {
        var view = view();
        return view != null && view.game().result() == null;
    }
    @Override protected Presentation snapshot() {
        var t = table(); var v = view();
        if (t == null || v == null || t.clientRoom() == null || v.game().result() == null) return null;
        var state = McrClientDefinition.state(t);
        var deck = state.deck();
        return new Presentation(v.revision(), TableBoardState.live(v.game()), TableResultState.mcr(v.game(), v.participants()), t.clientRoom(),
            deck.preset(), deck.material(), deck.back(), deck.backPreset(), state.cloth(),
            tile -> TileMesh.artwork(deck.tile(tile)), v.game().phase() == McrGame.Phase.MATCH_END);
    }
    @Override protected void nextHandButton(net.minecraft.client.gui.navigation.ScreenRectangle bounds, float scale) {
        var v = view(); if (v == null || v.game().viewerSeat() < 0) return;
        var button = new MahjongButton(bounds.left(), bounds.top(), bounds.width(), bounds.height(),
            Component.translatable((v.confirmed() & (1 << v.game().viewerSeat())) != 0 ? "ui.mchjong.confirmed" : "mcr.mchjong.next_hand"), ignored -> {
                var current = view();
                if (pending || current == null || !current.canConfirmNextHand() || minecraft.getConnection() == null) return;
                pending = true;
                minecraft.getConnection().send(PayloadPackets.serverbound(new NextHandPayload(tablePos(),
                    current.tableId(), current.incarnation(), current.game().decision())));
                rebuild();
            }).primary().textScale(scale);
        button.active = !pending && v.canConfirmNextHand(); addRenderableWidget(button);
    }
    @Override protected Component progressText() {
        var v = view(); if (v == null || v.game().phase() != McrGame.Phase.HAND_END) return Component.empty();
        long elapsed = v.paused() ? 0 : table().clientViewAgeMillis() / 50;
        int seconds = (int) (Math.max(0, v.settlementTicks() - elapsed) + 19) / 20;
        return Component.translatable("ui.mchjong.settlement_reading", Integer.bitCount(v.confirmed()), 4, seconds);
    }
}
