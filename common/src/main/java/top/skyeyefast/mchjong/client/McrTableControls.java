package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.McrAction;
import top.skyeyefast.mchjong.engine.McrGame;
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.engine.McrView;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;

record McrTableControls(McrSession.View view) implements ChineseTableControls {
    private McrView game() { return view.game(); }
    @Override public UUID tableId() { return view.tableId(); }
    @Override public UUID incarnation() { return view.incarnation(); }
    @Override public long revision() { return view.revision(); }
    @Override public long decision() { return game().decision(); }
    @Override public int handNumber() { return game().handNumber(); }
    @Override public boolean paused() { return view.paused(); }
    @Override public boolean ended() { return game().result() != null; }
    @Override public TimeControl.Clock clock() { return view.clocks().get(game().viewerSeat()); }
    @Override public List<String> effectsSince(ChineseTableControls previous) {
        return McrTableAdapter.between(((McrTableControls) previous).game(), game());
    }

    @Override public List<Button> buttons(boolean immersive, int selected) {
        var actions = game().actions();
        var buttons = new ArrayList<Button>();
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            var type = action.type();
            if (type == McrAction.Type.DISCARD || type == McrAction.Type.REPLACE_FLOWER) continue;
            if (game().handling() == null ? type == McrAction.Type.DRAW : !immersive && switch (type) {
                case SHUFFLE, BUILD_WALL, TAKE_PACKET, DRAW, PICK_UP_DICE -> true;
                default -> false;
            }) continue;
            buttons.add(new Button(index, label(action), action.tiles(), type == McrAction.Type.WIN));
        }
        return buttons;
    }

    private Component label(McrAction action) {
        String name = action.type().name().toLowerCase(Locale.ROOT);
        if (game().phase() == McrGame.Phase.TURN) {
            if (action.type() == McrAction.Type.WIN) name = "self_drawn";
            if (action.type() == McrAction.Type.MELDED_KONG) name = "added_kong";
        }
        return Component.translatable("mcr.mchjong.action." + name);
    }

    @Override public int tileAction(int tile) {
        var actions = game().actions();
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            if (action.type() == McrAction.Type.DISCARD && action.tiles().contains(tile)) return index;
        }
        return -1;
    }

    @Override public List<Component> seatLabels() {
        return IntStream.range(0, 4).mapToObj(seat -> ChineseTableControls.seatWind(seat, game().dealer(),
            game().seats().get(seat).winForbidden() ? Component.translatable("mcr.mchjong.win_forbidden") : null)).toList();
    }

    @Override public Status status() {
        var status = ChineseTableControls.status("mcr", paused(), game().responded());
        if (status != null) return status;
        if (game().phase() == McrGame.Phase.INITIAL_FLOWERS || game().phase() == McrGame.Phase.REPLACE_FLOWER)
            return new Status(Component.translatable("mcr.mchjong.flower_replacement", view.participants().get(game().turn()).name()), MahjongUi.ACCENT);
        return null;
    }

    @Override public TableResultState result(TableRoomView room) { return McrTableAdapter.result(game(), view.participants()); }
    @Override public boolean finished() { return game().phase() == McrGame.Phase.MATCH_END; }
    @Override public boolean canConfirm() { return view.canConfirmNextHand(); }
    @Override public boolean confirmed() { return (view.confirmed() & 1 << game().viewerSeat()) != 0; }
    @Override public Component progressText(long ageMillis) {
        if (game().phase() != McrGame.Phase.HAND_END) return Component.empty();
        int seconds = ChineseTableControls.settlementSeconds(view.settlementTicks(), paused(), ageMillis);
        return Component.translatable("ui.mchjong.settlement_reading", Integer.bitCount(view.confirmed()), 4, seconds);
    }
}
