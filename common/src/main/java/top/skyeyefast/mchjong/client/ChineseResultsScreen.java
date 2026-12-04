package top.skyeyefast.mchjong.client;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.TableSession;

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
        return new Presentation(controls.revision(), controls.decision(), controls.handNumber(), state.model().board(), controls.result(room), room,
            deck.preset(), deck.material(), deck.back(), deck.backPreset(), state.cloth(),
            tile -> TileMesh.artwork(deck.tile(tile)), room.lifecycle() == TableSession.Lifecycle.FINISHED);
    }
}
