package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.network.NextHandPayload;
import top.skyeyefast.mchjong.network.PayloadPackets;

/** Presents and confirms the settlement of a Chinese mahjong hand. */
final class ChineseResultsScreen extends TableResultsScreen {
    private final ChineseClientDefinition definition;

    ChineseResultsScreen(ChineseClientDefinition definition, BlockPos pos, boolean immersive) {
        super(pos, immersive, Component.translatable(definition.key() + ".mchjong.results"));
        this.definition = definition;
    }

    boolean matches(ChineseClientDefinition definition, BlockPos pos) {
        return this.definition == definition && tablePos().equals(pos);
    }

    @Override protected boolean resultCleared() {
        var state = definition.snapshot(table());
        return state != null && state.controls() != null && !state.controls().ended();
    }

    @Override protected Presentation snapshot() {
        var table = table();
        var state = definition.snapshot(table);
        if (state == null || state.controls() == null || !state.controls().ended() || table.clientRoom() == null) return null;
        var controls = state.controls();
        var deck = state.deck();
        var room = table.clientRoom();
        return new Presentation(controls.revision(), state.model().board(), controls.result(room), room,
            deck.preset(), deck.material(), deck.back(), deck.backPreset(), state.cloth(),
            tile -> TileMesh.artwork(deck.tile(tile)), controls.finished());
    }

    @Override protected void nextHandButton(ScreenRectangle bounds, float scale) {
        var state = definition.snapshot(table());
        if (state == null || state.controls() == null || state.model().board().viewerSeat() < 0) return;
        var controls = state.controls();
        var button = new MahjongButton(bounds.left(), bounds.top(), bounds.width(), bounds.height(),
            Component.translatable(controls.confirmed() ? definition.confirmedKey() : definition.key() + ".mchjong.next_hand"), ignored -> {
                var latest = definition.snapshot(table());
                var current = latest == null ? null : latest.controls();
                if (pending || current == null || !current.canConfirm() || minecraft.getConnection() == null) return;
                pending = true;
                minecraft.getConnection().send(PayloadPackets.serverbound(new NextHandPayload(tablePos(),
                    current.tableId(), current.incarnation(), current.decision())));
                rebuild();
            }).primary().textScale(scale);
        button.active = !pending && controls.canConfirm();
        addRenderableWidget(button);
    }

    @Override protected Component progressText() {
        var state = definition.snapshot(table());
        return state == null || state.controls() == null ? Component.empty() : state.controls().progressText(table().clientViewAgeMillis());
    }
}
