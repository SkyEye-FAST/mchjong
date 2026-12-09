package top.skyeyefast.mchjong.client;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.CalculatorImports;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TableSession;

/** Presents and confirms the settlement of a Chinese mahjong hand. */
final class ChineseResultsScreen extends TableResultsScreen {
    private final ChineseClientDefinition definition;
    // Building a result computes the waits of ready hands, so it is rebuilt only for a new revision or room view.
    private TableRoomView resultRoom;
    private long resultRevision = Long.MIN_VALUE;
    private TableResultState result;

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

    @Override protected java.util.List<CalculatorInput> calculatorInputs() {
        var state = definition.snapshot(table());
        if (state == null) return java.util.List.of();
        return switch (state.controls()) {
            case McrTableControls controls -> CalculatorImports.fromLive(controls.view().game());
            case SichuanTableControls controls -> CalculatorImports.fromLive(controls.view().game());
            case TaiwanTableControls controls -> CalculatorImports.fromLive(controls.view().game());
            case HongKongTableControls controls -> CalculatorImports.fromLive(controls.view().game());
            case ZungJungTableControls controls -> CalculatorImports.fromLive(controls.view().game());
            case null, default -> java.util.List.of();
        };
    }

    @Override protected Presentation snapshot() {
        var table = table();
        var state = definition.snapshot(table);
        if (state == null || state.controls() == null || !state.controls().ended() || table.clientRoom() == null) return null;
        var controls = state.controls();
        var deck = state.deck();
        var room = table.clientRoom();
        if (room != resultRoom || controls.revision() != resultRevision) {
            result = controls.result(room);
            resultRoom = room;
            resultRevision = controls.revision();
        }
        return new Presentation(controls.revision(), controls.decision(), controls.handNumber(), state.model().board(), result, room,
            deck.preset(), deck.material(), deck.back(), deck.backPreset(), state.cloth(),
            tile -> TileMesh.artwork(deck.tile(tile)), room.lifecycle() == TableSession.Lifecycle.FINISHED);
    }
}
