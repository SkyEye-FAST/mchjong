package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TaiwanAction;
import top.skyeyefast.mchjong.engine.TaiwanSession;
import top.skyeyefast.mchjong.engine.TaiwanView;
import top.skyeyefast.mchjong.engine.TaiwanWinContext;
import top.skyeyefast.mchjong.engine.TimeControl;

record TaiwanTableControls(TaiwanSession.View view) implements ChineseTableControls {
    private TaiwanView game() { return view.game(); }
    @Override public UUID tableId() { return view.tableId(); }
    @Override public UUID incarnation() { return view.incarnation(); }
    @Override public long revision() { return view.revision(); }
    @Override public long decision() { return game().decision(); }
    @Override public int handNumber() { return view.handNumber(); }
    @Override public boolean paused() { return view.paused(); }
    @Override public boolean ended() { return game().result() != null; }
    @Override public TimeControl.Clock clock() { return view.clock(); }
    @Override public List<String> effectsSince(ChineseTableControls previous) {
        return TaiwanTableAdapter.between(((TaiwanTableControls) previous).view(), view);
    }

    @Override public List<Button> buttons(boolean immersive, int selected) {
        var actions = game().actions();
        var buttons = new ArrayList<Button>();
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            var type = action.type();
            if (type == TaiwanAction.Type.DISCARD || !immersive && game().handling() != null && switch (type) {
                case SHUFFLE, BUILD_WALL, TAKE_PACKET, DRAW, PICK_UP_DICE -> true;
                default -> false;
            }) continue;
            var label = Component.translatable("taiwan.mchjong.action." + type.name().toLowerCase(Locale.ROOT));
            buttons.add(new Button(index, label, action.tiles(), type == TaiwanAction.Type.WIN));
        }
        return buttons;
    }

    @Override public int tileAction(int tile) {
        var actions = game().actions();
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            if (action.type() == TaiwanAction.Type.DISCARD && action.tiles().contains(tile)) return index;
        }
        return -1;
    }

    @Override public List<Component> seatLabels() {
        return IntStream.range(0, 4).mapToObj(seat -> ChineseTableControls.seatWind(seat, game().dealer(),
            game().seats().get(seat).ready() != TaiwanWinContext.Ready.NONE ? Component.translatable("taiwan.mchjong.ready") : null)).toList();
    }

    @Override public Status status() { return ChineseTableControls.status("taiwan", paused(), game().responded()); }
    @Override public TableResultState result(TableRoomView room) { return TaiwanTableAdapter.result(view); }
    @Override public boolean finished() { return view.lifecycle() == TableSession.Lifecycle.FINISHED; }
    @Override public boolean canConfirm() {
        return view.lifecycle() == TableSession.Lifecycle.PLAYING && !paused() && game().recipient() >= 0 && !confirmed();
    }
    @Override public boolean confirmed() { return (view.confirmed() & 1 << game().recipient()) != 0; }
    @Override public Component progressText(long ageMillis) {
        if (view.lifecycle() != TableSession.Lifecycle.PLAYING) return Component.empty();
        int seconds = ChineseTableControls.settlementSeconds(200 - view.age(), paused(), ageMillis);
        return Component.translatable("ui.mchjong.settlement_reading", Integer.bitCount(view.confirmed()), 4, seconds);
    }
}
