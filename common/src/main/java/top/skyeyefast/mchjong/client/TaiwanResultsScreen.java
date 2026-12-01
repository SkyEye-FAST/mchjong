package top.skyeyefast.mchjong.client;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.TaiwanSession;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.NextHandPayload;

/** Rule-specific synchronization for the shared settlement interface. */
public final class TaiwanResultsScreen extends TableResultsScreen {
    public TaiwanResultsScreen(BlockPos pos) { this(pos, false); }
    public TaiwanResultsScreen(BlockPos pos, boolean immersive) {
        super(pos, immersive, Component.translatable("taiwan.mchjong.results"));
    }
    private TaiwanSession.View view() { return TaiwanClientDefinition.view(table()); }
    @Override protected boolean resultCleared() {
        var view = view();
        return view != null && view.game().result() == null;
    }
    @Override protected Presentation snapshot() {
        var t = table(); var v = view();
        if (t == null || v == null || t.clientRoom() == null || v.game().result() == null) return null;
        var state = TaiwanClientDefinition.state(t);
        var deck = state.deck();
        return new Presentation(v.revision(), state.model().board(), TaiwanTableAdapter.result(v), t.clientRoom(),
            deck.preset(), deck.material(), deck.back(), deck.backPreset(), state.cloth(),
            tile -> TileMesh.artwork(deck.tile(tile)), v.lifecycle() == top.skyeyefast.mchjong.engine.TableSession.Lifecycle.FINISHED);
    }
    @Override protected void nextHandButton(net.minecraft.client.gui.navigation.ScreenRectangle bounds, float scale) {
        var v = view(); if (v == null || v.game().recipient() < 0) return;
        var button = new MahjongButton(bounds.left(), bounds.top(), bounds.width(), bounds.height(),
            Component.translatable((v.confirmed() & (1 << v.game().recipient())) != 0 ? "ui.mchjong.confirmed" : "taiwan.mchjong.next_hand"), ignored -> {
                var current = view();
                if (pending || current == null || !canConfirm(current) || minecraft.getConnection() == null) return;
                pending = true;
                minecraft.getConnection().send(PayloadPackets.serverbound(new NextHandPayload(tablePos(),
                    current.tableId(), current.incarnation(), current.game().decision())));
                rebuild();
            }).primary().textScale(scale);
        button.active = !pending && canConfirm(v); addRenderableWidget(button);
    }
    private boolean canConfirm(TaiwanSession.View v) {
        return v.lifecycle() == top.skyeyefast.mchjong.engine.TableSession.Lifecycle.PLAYING && !v.paused()
            && v.game().recipient() >= 0 && (v.confirmed() & 1 << v.game().recipient()) == 0;
    }
    @Override protected Component progressText() {
        var v = view(); if (v == null || v.lifecycle() != top.skyeyefast.mchjong.engine.TableSession.Lifecycle.PLAYING) return Component.empty();
        long elapsed = v.paused() ? 0 : table().clientViewAgeMillis() / 50;
        int seconds = (int) (Math.max(0, 200 - v.age() - elapsed) + 19) / 20;
        return Component.translatable("ui.mchjong.settlement_reading", Integer.bitCount(v.confirmed()), 4, seconds);
    }
}
