package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.text.CountedText;

import java.util.List;
import java.util.ArrayList;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.PlayerPresence;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

/** Shared player cards, presence, score, public hand summaries and focus presentation. */
final class TableHud {
    /**
     * A seat plate: a groove in the seated view and a translucent plate over the immersive table; the viewer's plate
     * is red, and the seat whose turn it is has a brass frame.
     */
    static void surface(GuiGraphics g, int x, int y, int width, int height, boolean immersive, boolean own, boolean turn) {
        if (immersive) g.fill(x, y, x + width, y + height, own ? MahjongUi.PLATE_OWN : MahjongUi.PLATE);
        else if (own) MahjongUi.ownGroove(g, x, y, width, height);
        else MahjongUi.groove(g, x, y, width, height);
        if (turn) g.renderOutline(x - 1, y - 1, width + 2, height + 2, MahjongUi.BRASS);
    }
    /** Draws a portrait filling a square of {@code size} canvas pixels at the given corner. */
    interface Portrait { void draw(int x, int y, int size); }

    /**
     * An immersive seat at {@link TableCanvas#card}: the portrait without a frame, the name on a dark strip beneath it,
     * lacquered for the viewer and underlined in brass on that seat's turn. Points stand on the console instead.
     */
    static void immersiveSeat(GuiGraphics g, Font font, ScreenRectangle box, Component name, int nameColor,
                              boolean own, boolean turn, Portrait portrait) {
        int unit = TableCanvas.interfaceScale(true);
        int size = TableCanvas.PORTRAIT * unit;
        portrait.draw(box.left() + (box.width() - size) / 2, box.top(), size);
        int stripY = box.top() + size + 2 * unit, stripHeight = TableCanvas.NAME_STRIP * unit;
        // The name is a size smaller than other interface text; its strip fits it within the seat's width.
        int text = Math.max(1, unit * 2 / 3);
        int stripWidth = Math.clamp((font.width(name) + 6) * text, TableCanvas.PORTRAIT * unit, box.width());
        int stripX = box.left() + (box.width() - stripWidth) / 2;
        g.fill(stripX, stripY, stripX + stripWidth, stripY + stripHeight, own ? MahjongUi.PLATE_OWN : MahjongUi.PLATE);
        if (turn) g.fill(stripX, stripY + stripHeight, stripX + stripWidth, stripY + stripHeight + unit, MahjongUi.BRASS);
        g.pose().pushPose();
        g.pose().translate(stripX + 3 * text, stripY + (stripHeight - 8 * text) / 2, 0);
        g.pose().scale(text, text, 1);
        MahjongUi.text(g, font, name, 0, 0, stripWidth / text - 6, nameColor, true, true);
        g.pose().popPose();
    }

    static void text(Font font, GuiGraphics g, Component text, int x, int y, int width, int color, float scale) {
        g.pose().pushPose(); g.pose().translate(x, y, 0); g.pose().scale(scale, scale, 1);
        MahjongUi.text(g, font, text, 0, 0, (int) (width / scale), color, false);
        g.pose().popPose();
    }

    static List<ScreenRectangle> exclusions(Screen screen, ScreenRectangle hand, ScreenRectangle popup, TableBoard board) {
        var occupied = new ArrayList<ScreenRectangle>();
        for (var child : screen.children()) if (child instanceof AbstractWidget widget && widget.visible)
            occupied.add(widget.getRectangle());
        if (hand != null) occupied.add(hand);
        if (popup != null) occupied.add(popup);
        if (board != null) occupied.add(board.centerBounds());
        return occupied;
    }

    static void render(Font font, GuiGraphics g, TableBoardState state, TableRoomView room, List<Component> statuses,
                       int width, int height, boolean immersive, List<ScreenRectangle> occupied, TileFacePreset preset, TileMaterial material,
                       net.minecraft.world.item.DyeColor back, net.minecraft.resources.ResourceLocation backPreset,
                       int mouseX, int mouseY, java.util.function.IntUnaryOperator artwork) {
        var settings = TableSettings.get();
        if (!immersive && (settings.show(TableSettings.Information.ROUND) || settings.show(TableSettings.Information.REMAINING))) {
            int header = Math.min(280, Math.max(84, width - 224));
            MahjongUi.panel(g, 8, 7, header, 36);
            occupied.add(new ScreenRectangle(8, 7, header, 36));
            if (settings.show(TableSettings.Information.ROUND)) MahjongUi.text(g, font,
                state.indicator() == null ? state.roundLabel() : state.indicator().title(), 15, 14, header - 14, MahjongUi.TEXT, false, true);
            if (settings.show(TableSettings.Information.REMAINING)) MahjongUi.text(g, font,
                Component.translatable("ui.mchjong.remaining.short", state.remaining()), 15, 27, header - 14, MahjongUi.MUTED, false, true);
        }
        boolean visible = settings.show(TableSettings.Information.NAMES) || settings.show(TableSettings.Information.POINTS)
            || settings.show(TableSettings.Information.WINDS)
            || settings.show(TableSettings.Information.STATUS) || settings.show(TableSettings.Information.MELDS)
            || settings.show(TableSettings.Information.RANKS);
        for (int seat = 0; visible && seat < state.players(); seat++) {
            var p = state.seats().get(seat); var member = room.seats().get(seat);
            int w = (width - 16 - (state.players() - 1) * 4) / state.players(), x = 8 + seat * (w + 4), y = 48;
            int meldWidth = settings.show(TableSettings.Information.MELDS) ? RiichiHud.summaryTileWidth(p.melds(), seat, w - 10) : 0;
            boolean summary = !p.melds().isEmpty() && settings.show(TableSettings.Information.MELDS);
            int h = RiichiHud.seatedCardHeight(summary, meldWidth);
            if (immersive) { var rect = TableCanvas.card(TableBoard.side(seat, state.viewerSeat(), state.players()));
                x = rect.left(); y = rect.top(); w = rect.width(); h = rect.height(); }
            boolean turn = seat == state.turn() && settings.show(TableSettings.Information.TURN);
            boolean disconnected = member.presence() == PlayerPresence.DISCONNECTED;
            if (!immersive) surface(g, x, y, w, h, false, seat == state.viewerSeat(), turn);
            occupied.add(new ScreenRectangle(x, y, w, h));
            Component name = settings.show(TableSettings.Information.NAMES)
                ? member.participant().bot() && !member.participant().entityBot()
                    ? Component.translatable("ui.mchjong.bot.short", seat + 1)
                    : RoomMembers.name(member.participant().name()) : Component.empty();
            if (immersive) {
                immersiveSeat(g, font, new ScreenRectangle(x, y, w, h), name, disconnected ? MahjongUi.NEGATIVE : MahjongUi.TEXT,
                    seat == state.viewerSeat(), turn, (px, py, size) -> PlayerPortrait.draw(g, member.participant(), px, py, size));
            } else {
            int inset = settings.show(TableSettings.Information.NAMES) ? PlayerPortrait.draw(g, member.participant(), x + 5, y + 2, 10) : 0;
            boolean badge = settings.show(p.variant() == top.skyeyefast.mchjong.engine.MahjongVariant.SICHUAN
                ? TableSettings.Information.STATUS : TableSettings.Information.WINDS);
            Component score = badge && state.indicator() != null ? state.indicator().seats().get(seat) : Component.empty();
            if (settings.show(TableSettings.Information.POINTS)) score = score.copy()
                .append(score.getString().isEmpty() ? "" : " ").append(Long.toString(p.points()));
            int color = disconnected ? MahjongUi.NEGATIVE : MahjongUi.TEXT;
            text(font, g, name, x + 5 + inset, y + 4, w - inset - 18, color, 1);
            text(font, g, score, x + 5, y + 14, w - 10, disconnected ? MahjongUi.NEGATIVE : turn ? MahjongUi.ACCENT : MahjongUi.MUTED, 1);
            if (summary) {
                if (meldWidth == 0) MahjongUi.text(g, font, CountedText.of("ui.mchjong.meld_groups", 0, p.melds().size()), x + 5, y + 25, w - 10, MahjongUi.MUTED, false);
                else { int mx = x + 5; for (var meld : p.melds()) { TileGui.meldArtwork(g, p.layout(meld, seat), mx, y + 27, meldWidth, 0, preset, material, back, backPreset, artwork); mx += TileGui.meldWidth(p.layout(meld, seat), meldWidth) + 2; } }
            }
            }
            if (member.presence() == PlayerPresence.AWAY) g.renderOutline(x + w - 12, y + 20, 6, 6, MahjongUi.MUTED);
            if (disconnected) g.fill(x + w - 12, y + 20, x + w - 6, y + 26, MahjongUi.NEGATIVE);
            if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h) {
                Component hover = RoomMembers.name(member.participant().name()).copy().append("\n").append(CountedText.of("ui.mchjong.points", 0, p.points()))
                    .append("\n").append(statuses.get(seat));
                if (settings.show(TableSettings.Information.RANKS)) hover = hover.copy().append("\n").append(Component.translatable("ui.mchjong.rank", 1 + state.seats().stream().filter(other -> other.points() > p.points()).count()));
                if (member.presence() != PlayerPresence.SEATED) hover = hover.copy().append("\n").append(RoomMembers.presence(member.presence()));
                g.renderTooltip(font, font.split(hover, 260), mouseX, mouseY);
            }
        }
        // Immersive, the river outlines the focused discard itself; the badge stands in only for a hidden river.
        if (room.exitVote() == null && state.focus() != null && (!immersive && settings.show(TableSettings.Information.FOCUS) || !settings.showRiver)) {
            int scale = TableCanvas.interfaceScale(immersive);
            var label = Component.translatable("ui.mchjong.focus");
            int preferred = immersive ? TableCanvas.card(1).bottom() + 4 * scale : 84;
            var bounds = TableStatusLayout.focus(width, height, (font.width(label) + 27) * scale,
                17 * scale, 4 * scale, preferred, occupied);
            if (bounds == null || bounds.width() < 22 * scale) return;
            int x = bounds.left(), y = bounds.top(), span = bounds.width();
            MahjongUi.groove(g, x, y, span, 17 * scale);
            text(font, g, label, x + 4 * scale, y + 5 * scale, span - 22 * scale, MahjongUi.ACCENT, scale);
            TileGui.tileArtwork(g, state.focus().tile(), x + span - 15 * scale, y + scale, 9 * scale, false, false, false, false, 0, preset, material, back, backPreset, artwork);
        }
    }
}
