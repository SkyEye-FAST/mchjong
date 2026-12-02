package top.skyeyefast.mchjong.hongkong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.client.ChineseTableControls;
import top.skyeyefast.mchjong.client.TableResultState;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.hongkong.engine.HongKongAction;
import top.skyeyefast.mchjong.hongkong.engine.HongKongGame;
import top.skyeyefast.mchjong.hongkong.engine.HongKongSession;
import top.skyeyefast.mchjong.hongkong.engine.HongKongView;

record HongKongTableControls(HongKongSession.View view) implements ChineseTableControls {
    private HongKongView game() { return view.game(); }
    @Override public UUID tableId() { return view.tableId(); }
    @Override public UUID incarnation() { return view.incarnation(); }
    @Override public long revision() { return view.revision(); }
    @Override public long decision() { return game().decision(); }
    @Override public int handNumber() { return game().handNumber(); }
    @Override public boolean paused() { return view.paused(); }
    @Override public boolean ended() { return game().result() != null; }
    @Override public TimeControl.Clock clock() { return view.clocks().get(game().viewerSeat()); }
    @Override public List<String> effectsSince(ChineseTableControls previous) {
        return HongKongTableAdapter.between(((HongKongTableControls) previous).game(), game());
    }

    @Override public List<Button> buttons(boolean immersive, int selected) {
        var actions = game().actions();
        var buttons = new ArrayList<Button>();
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            var type = action.type();
            if (type == HongKongAction.Type.DISCARD) continue;
            if (game().handling() == null ? type == HongKongAction.Type.DRAW && actions.size() == 1
                : !immersive && switch (type) {
                    case SHUFFLE, BUILD_WALL, TAKE_PACKET, DRAW, PICK_UP_DICE -> true;
                    default -> false;
                }) continue;
            buttons.add(new Button(index, Component.translatable(actionKey(type, game())), action.tiles(),
                type == HongKongAction.Type.WIN || type == HongKongAction.Type.FLOWER_WIN));
        }
        return buttons;
    }

    static String actionKey(HongKongAction.Type type, HongKongView before) {
        String name = type.name().toLowerCase(Locale.ROOT);
        return switch (type) {
            case SHUFFLE, BUILD_WALL, PICK_UP_DICE, ROLL_DICE, TAKE_PACKET, DRAW, DISCARD, PASS -> "action.mchjong." + name;
            case WIN -> {
                if (before.phase() == HongKongGame.Phase.TURN) yield "hong_kong.mchjong.action.self_drawn";
                yield before.focus() != null && before.focus().claim() != HongKongGame.Claim.DISCARD
                    ? "hong_kong.mchjong.action.rob_kong" : "hong_kong.mchjong.action.win";
            }
            case FLOWER_WIN -> "hong_kong.mchjong.action.flower_win";
            default -> "hong_kong.mchjong.action." + name;
        };
    }

    @Override public int tileAction(int tile) {
        var actions = game().actions();
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            if (action.type() == HongKongAction.Type.DISCARD && action.tiles().contains(tile)) return index;
        }
        return -1;
    }

    @Override public List<Component> seatLabels() {
        return IntStream.range(0, 4).mapToObj(seat -> ChineseTableControls.seatWind(seat, game().dealer(), null)).toList();
    }

    @Override public Status status() { return ChineseTableControls.status("hong_kong", paused(), game().responded()); }
    @Override public TableResultState result(TableRoomView room) {
        return HongKongTableAdapter.result(game(), view.participants(), game().viewerSeat());
    }
    @Override public boolean finished() { return game().phase() == HongKongGame.Phase.MATCH_END; }
    @Override public boolean canConfirm() { return view.canConfirmNextHand(); }
    @Override public boolean confirmed() { return (view.confirmed() & 1 << game().viewerSeat()) != 0; }
    @Override public Component progressText(long ageMillis) {
        if (game().phase() != HongKongGame.Phase.HAND_END) return Component.empty();
        int seconds = ChineseTableControls.settlementSeconds(view.settlementTicks(), paused(), ageMillis);
        return Component.translatable("ui.mchjong.settlement_reading", Integer.bitCount(view.confirmed()), 4, seconds);
    }
}
