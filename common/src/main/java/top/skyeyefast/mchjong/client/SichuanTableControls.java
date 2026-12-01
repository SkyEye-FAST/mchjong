package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.SichuanAction;
import top.skyeyefast.mchjong.engine.SichuanGame;
import top.skyeyefast.mchjong.engine.SichuanSession;
import top.skyeyefast.mchjong.engine.SichuanView;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.text.CountedText;

record SichuanTableControls(SichuanSession.View view) implements ChineseTableControls {
    private SichuanView game() { return view.game(); }
    @Override public UUID tableId() { return view.tableId(); }
    @Override public UUID incarnation() { return view.incarnation(); }
    @Override public long revision() { return view.revision(); }
    @Override public long decision() { return game().decision(); }
    @Override public int handNumber() { return game().handNumber(); }
    @Override public boolean paused() { return view.paused(); }
    @Override public boolean ended() { return game().result() != null; }
    @Override public TimeControl.Clock clock() { return view.clocks().get(game().viewerSeat()); }
    @Override public List<String> effectsSince(ChineseTableControls previous) {
        return SichuanTableAdapter.between(((SichuanTableControls) previous).game(), game());
    }

    @Override public List<Button> buttons(boolean immersive, int selected) {
        var actions = game().actions();
        var buttons = new ArrayList<Button>();
        if (game().phase() == SichuanGame.Phase.VOIDING && selected >= 0) {
            int index = tileAction(selected);
            if (index >= 0) buttons.add(button(index, actions.get(index)));
        }
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            var type = action.type();
            if (type == SichuanAction.Type.DISCARD || type == SichuanAction.Type.DRAW
                || type == SichuanAction.Type.VOID_SUIT && !action.tiles().isEmpty()) continue;
            if (!immersive && game().handling() != null && switch (type) {
                case SHUFFLE, BUILD_WALL, TAKE_PACKET, PICK_UP_DICE -> true;
                default -> false;
            }) continue;
            buttons.add(button(index, action));
        }
        return buttons;
    }

    private static Button button(int index, SichuanAction action) {
        var type = action.type();
        var label = type == SichuanAction.Type.VOID_SUIT
            ? Component.translatable("sichuan.mchjong.void_choice", Component.translatable("sichuan.mchjong.suit." + action.suit()))
            : Component.translatable("sichuan.mchjong.action." + type.name().toLowerCase(Locale.ROOT));
        return new Button(index, label, action.tiles(), type == SichuanAction.Type.WIN);
    }

    @Override public int tileAction(int tile) {
        var actions = game().actions();
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            if ((action.type() == SichuanAction.Type.DISCARD || action.type() == SichuanAction.Type.VOID_SUIT)
                && action.tiles().contains(tile)) return index;
        }
        return -1;
    }

    @Override public void chooseTile(int tile, IntConsumer discard, IntConsumer select) {
        int index = tileAction(tile);
        if (index < 0) return;
        if (game().phase() == SichuanGame.Phase.VOIDING) select.accept(tile);
        else discard.accept(index);
    }

    @Override public List<Component> seatLabels() { return game().seats().stream().map(SichuanTableAdapter::status).toList(); }
    @Override public Status status() { return ChineseTableControls.status("sichuan", paused(), game().submitted()); }

    @Override public Component narration(Component title, TableRoomView room) {
        var message = title.copy();
        for (int seat = 0; seat < 4; seat++)
            message.append("\n").append(room.seats().get(seat).participant().name())
                .append(" ").append(SichuanTableAdapter.status(game().seats().get(seat)));
        return message;
    }

    @Override public void renderStatus(GuiGraphicsExtractor graphics, Font font, int width, int height, boolean immersive,
                                       List<ScreenRectangle> occupied, TableRoomView room, IntFunction<Component> tileLabel) {
        ChineseTableControls.super.renderStatus(graphics, font, width, height, immersive, occupied, room, tileLabel);
        var claims = SichuanTableAdapter.claims(game()).stream().filter(claim -> claim.winners().size() > 1).toList();
        if (claims.isEmpty()) return;
        float scale = TableCanvas.interfaceScale(immersive);
        int left = (int) (width / scale / 4), span = (int) (width / scale / 2), top = 198;
        if (!immersive) {
            var bounds = TableStatusLayout.of(width, height, span,
                (claims.size() - 1) * 11 + font.lineHeight + 1, 4, occupied);
            if (bounds == null) return;
            left = bounds.left(); span = bounds.width(); top = bounds.top();
        }
        graphics.pose().pushMatrix(); graphics.pose().scale(scale, scale);
        for (var claim : claims) {
            String names = String.join(" / ", claim.winners().stream()
                .map(seat -> room.seats().get(seat).participant().name()).toList());
            MahjongUi.text(graphics, font, Component.translatable("ui.mchjong.annotation",
                    Component.translatable("sichuan.mchjong.multiple_winners", names), tileLabel.apply(claim.tile())),
                left, top, span, MahjongUi.POSITIVE, true);
            top += 11;
        }
        graphics.pose().popMatrix();
    }

    @Override public TableResultState result(TableRoomView room) {
        return SichuanTableAdapter.result(game().rules(), game().result(), game().seats(), game().scores(), game().viewerSeat(),
            room.seats().stream().map(seat -> seat.participant()).toList());
    }
    @Override public boolean finished() { return game().phase() == SichuanGame.Phase.MATCH_END; }
    @Override public boolean canConfirm() { return view.canConfirmNextHand(); }
    @Override public boolean confirmed() { return (view.confirmed() & 1 << game().viewerSeat()) != 0; }
    @Override public Component progressText(long ageMillis) {
        if (game().phase() != SichuanGame.Phase.HAND_END) return Component.empty();
        int seconds = ChineseTableControls.settlementSeconds(view.settlementTicks(), paused(), ageMillis);
        return CountedText.of("sichuan.mchjong.reading", 2, view.confirmedCount(), 4, seconds);
    }
}
