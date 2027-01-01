package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.text.CountedText;

import java.util.List;
import java.util.ArrayList;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.PlayerPresence;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

/** Shared player cards, presence, score, public hand summaries and focus presentation. */
final class TableHud {
    private static final float MIN_NAME_SCALE = 0.62f;
    static final int SIDE_ROLE_HEIGHT = 14;
    /**
     * A seat plate: a groove in the seated view and a translucent plate over the immersive table; the viewer's plate
     * is red, and the seat whose turn it is has a brass frame.
     */
    static void surface(GuiGraphicsExtractor g, int x, int y, int width, int height, boolean immersive, boolean own, boolean turn) {
        if (immersive) g.fill(x, y, x + width, y + height, own ? MahjongUi.PLATE_OWN : MahjongUi.PLATE);
        else if (own) MahjongUi.ownGroove(g, x, y, width, height);
        else MahjongUi.groove(g, x, y, width, height);
        if (turn) g.outline(x - 1, y - 1, width + 2, height + 2, MahjongUi.BRASS);
    }
    /** Draws a portrait filling a square of {@code size} canvas pixels at the given corner. */
    interface Portrait { void draw(int x, int y, int size); }

    /**
     * An immersive seat at {@link TableCanvas#card}: the portrait without a frame and the name and seat information
     * on a dark strip. The seat information can be empty when it is shown on the display panel.
     * The viewer and opposite seat read across to leave the ends of the table clear. In Facing You the side seats
     * stack the two lines. The strip is lacquered for the viewer and underlined in brass on that seat's turn.
     */
    static boolean immersiveSeat(GuiGraphicsExtractor g, Font font, ScreenRectangle box, Component name, Component seatLabel,
                                 int nameColor, boolean own, boolean turn, boolean opposite, Portrait portrait) {
        return immersiveSeat(g, font, box, name, Component.empty(), seatLabel, nameColor, own, turn, opposite, portrait);
    }

    static boolean immersiveSeat(GuiGraphicsExtractor g, Font font, ScreenRectangle box, Component name, Component status,
                                 Component seatLabel, int nameColor, boolean own, boolean turn, boolean opposite, Portrait portrait) {
        return immersiveSeat(g, font, box, name, status, seatLabel, Component.empty(), nameColor, own, turn, opposite, portrait);
    }

    static boolean immersiveSeat(GuiGraphicsExtractor g, Font font, ScreenRectangle box, Component name, Component status,
                                 Component seatLabel, Component role, int nameColor, boolean own, boolean turn, boolean opposite, Portrait portrait) {
        float unit = TableCanvas.interfaceScale(true);
        int size = Math.round(TableCanvas.PORTRAIT * unit), gap = Math.round(2 * unit);
        boolean row = own || opposite;
        boolean stacked = !row && TableCanvas.labelsOnCards();
        boolean hasRole = !role.getString().isEmpty();
        int roleHeight = !hasRole ? 0 : row ? TableCanvas.NAME_STRIP : SIDE_ROLE_HEIGHT;
        int stripUnits = (row ? TableCanvas.NAME_STRIP : TableCanvas.sideStripHeight()) + roleHeight;
        int stripHeight = Math.round(stripUnits * unit);
        if (row && hasRole) stripHeight = Math.min(stripHeight, box.height());
        int statusWidth = font.width(status);
        int statusSpace = row && statusWidth > 0 ? Math.round((statusWidth + 4) * unit) : 0;
        int nameWidth = font.width(name), labelWidth = font.width(seatLabel), roleWidth = font.width(role);
        int separation = nameWidth > 0 && labelWidth > 0 ? font.width(" ") : 0;
        int topWidth = stacked ? Math.max(nameWidth, labelWidth) + 4 : nameWidth + separation + labelWidth + 6;
        int preferredWidth = Math.round(Math.max(topWidth, hasRole ? roleWidth + (row ? 6 : 4) : 0) * unit);
        if (row && labelWidth == 0 && statusWidth == 0 && !hasRole && box.width() <= size + gap) {
            // Too narrow a canvas leaves only the portrait; the seat's tooltip names the player.
            portrait.draw(box.left(), box.top(), size);
            return nameWidth > 0;
        }
        // When a row cannot fit both the portrait and the seat information, give the strip the full row.
        int minimumText = hasRole ? Math.max(labelWidth, Math.round(roleWidth * MIN_NAME_SCALE)) + 6 : labelWidth + 3;
        boolean portraitFits = !row || !hasRole && labelWidth == 0
            || box.width() - statusSpace - size - gap >= Math.round(minimumText * unit);
        int stripX, stripY, stripWidth;
        if (row) {
            if (portraitFits) portrait.draw(box.left(), box.top(), size);
            stripX = box.left() + (portraitFits ? size + gap : 0);
            stripY = box.top() + (box.height() - stripHeight) / 2;
            stripWidth = Math.max(0, Math.min(preferredWidth, box.right() - statusSpace - stripX));
        } else {
            portrait.draw(box.left() + (box.width() - size) / 2, box.top(), size);
            // Keep the strip at least as wide as the portrait.
            stripWidth = Math.clamp(preferredWidth, size, box.width());
            stripX = box.left() + (box.width() - stripWidth) / 2;
            stripY = box.top() + size + gap;
        }
        g.fill(stripX, stripY, stripX + stripWidth, stripY + stripHeight, own ? MahjongUi.PLATE_OWN : MahjongUi.PLATE);
        if (turn) g.fill(stripX, stripY + stripHeight, stripX + stripWidth, stripY + stripHeight + Math.round(unit), MahjongUi.BRASS);
        g.pose().pushMatrix();
        int inset = stacked || !row && hasRole ? 2 : 3;
        float textUnit = row && hasRole ? Math.min(unit, stripHeight / (float) stripUnits) : unit;
        g.pose().translate(stripX + inset * textUnit, stripY + (stripHeight - (stripUnits - 2) * textUnit) / 2);
        g.pose().scale(textUnit, textUnit);
        int available = Math.max(0, Math.round(stripWidth / textUnit) - 2 * inset);
        boolean centered = !row || labelWidth == 0 && !hasRole;
        int nameSpace = !row || labelWidth == 0 ? available : portraitFits || hasRole ? Math.max(0, Math.min(nameWidth, available - labelWidth - separation)) : 0;
        float nameScale = nameWidth == 0 ? 1 : Math.min(1, Math.max(MIN_NAME_SCALE, (float) nameSpace / nameWidth));
        int textSpace = (int) Math.floor(nameSpace / nameScale + 0.0001f);
        boolean shortened = nameWidth > textSpace;
        if (nameSpace > 0) {
            g.pose().pushMatrix();
            g.pose().translate(0, (8 - 8 * nameScale) / 2);
            g.pose().scale(nameScale, nameScale);
            MahjongUi.text(g, font, name, 0, 0, textSpace, nameColor, centered, true);
            g.pose().popMatrix();
        }
        if (hasRole && available > 0) {
            // At the narrow side rails, keep both the team and the role rather than ellipsizing the distinguishing word.
            int wrap = !row && available < roleWidth * MIN_NAME_SCALE ? Math.round(roleWidth * MIN_NAME_SCALE) : roleWidth;
            var lines = font.split(role, wrap);
            int widest = lines.stream().mapToInt(font::width).max().orElse(1);
            float roleScale = Math.min(1, Math.min(available / (float) widest, roleHeight / (float) (9 * lines.size())));
            g.pose().pushMatrix();
            g.pose().translate(0, TableCanvas.NAME_STRIP - 1 + (roleHeight - 9 * lines.size() * roleScale) / 2);
            g.pose().scale(roleScale, roleScale);
            for (int i = 0; i < lines.size(); i++) {
                var line = lines.get(i);
                g.text(font, line, row ? 0 : Math.round((available / roleScale - font.width(line)) / 2), 9 * i,
                    nameColor == MahjongUi.NEGATIVE ? MahjongUi.NEGATIVE : MahjongUi.MUTED, true);
            }
            g.pose().popMatrix();
        }
        if (labelWidth > 0) {
            int labelX = stacked ? (available - labelWidth) / 2 : nameSpace > 0 ? nameSpace + separation : 0;
            int labelY = stacked ? TableCanvas.NAME_STRIP + roleHeight : 0;
            g.text(font, seatLabel, labelX, labelY, turn ? MahjongUi.ACCENT : MahjongUi.TEXT, true);
        }
        g.pose().popMatrix();
        if (statusWidth > 0) {
            float statusX = row ? stripX + stripWidth + 4 * unit : box.left() + (box.width() - statusWidth * unit) / 2;
            float statusY = row ? stripY + unit : box.bottom() + 2 * unit;
            g.pose().pushMatrix();
            g.pose().translate(statusX, statusY);
            g.pose().scale(unit, unit);
            g.text(font, status, 0, 0, MahjongUi.TEXT, true);
            g.pose().popMatrix();
        }
        return shortened;
    }

    private static boolean robbableKong(TableBoardState state) {
        return state.seats().stream().flatMap(seat -> seat.river().stream()).noneMatch(discard -> discard.tile() == state.focus().tile());
    }

    static void text(Font font, GuiGraphicsExtractor g, Component text, int x, int y, int width, int color, float scale) {
        g.pose().pushMatrix(); g.pose().translate(x, y); g.pose().scale(scale, scale);
        MahjongUi.text(g, font, text, 0, 0, (int) (width / scale), color, false);
        g.pose().popMatrix();
    }

    static List<ScreenRectangle> exclusions(Screen screen, ScreenRectangle hand, ScreenRectangle popup, TableBoard board) {
        var occupied = new ArrayList<ScreenRectangle>();
        for (var child : screen.children()) if (child instanceof AbstractWidget widget && widget.isVisible())
            occupied.add(widget.getRectangle());
        if (hand != null) occupied.add(hand);
        if (popup != null) occupied.add(popup);
        if (board != null) occupied.add(board.centerBounds());
        return occupied;
    }

    static ScreenRectangle seatedCardsBand(int width) {
        return new ScreenRectangle(0, RiichiHud.CARD_TOP, width, RiichiHud.SEATED_CARD_BOTTOM - RiichiHud.CARD_TOP);
    }

    static int seatedHeaderWidth(int width) {
        return TableToolbar.left(width, false, false) - 8 - 4;
    }

    static final int SEATED_REMAINING_BOTTOM = 16;

    static ScreenRectangle seatedRemaining(Font font, GuiGraphicsExtractor g, int width, int remaining) {
        var label = Component.translatable("ui.mchjong.remaining.short", remaining);
        int span = Math.min(seatedHeaderWidth(width), font.width(label));
        MahjongUi.text(g, font, label, 8, 6, span, MahjongUi.MUTED, false, true);
        return new ScreenRectangle(8, 6, span, SEATED_REMAINING_BOTTOM - 6);
    }

    static void status(Font font, GuiGraphicsExtractor g, Component message, int color, int width, int height,
                       boolean immersive, List<ScreenRectangle> occupied) {
        if (immersive) {
            float scale = TableCanvas.interfaceScale(true);
            g.nextStratum();
            g.pose().pushMatrix(); g.pose().scale(scale, scale);
            g.centeredText(font, message, (int) (width / scale) / 2, 183, color);
            g.pose().popMatrix();
            return;
        }
        var bounds = TableStatusLayout.of(width, height, font.width(message), font.lineHeight + 1, 4, occupied);
        if (bounds == null) return;
        MahjongUi.text(g, font, message, bounds.left(), bounds.top(), bounds.width(), color, true, true);
        occupied.add(bounds);
    }

    static void render(Font font, GuiGraphicsExtractor g, TableBoardState state, TableRoomView room, List<Component> statuses,
                       int width, int height, boolean immersive, List<ScreenRectangle> occupied, TileFacePreset preset, TileMaterial material,
                       net.minecraft.world.item.DyeColor back, net.minecraft.resources.Identifier backPreset,
                       int mouseX, int mouseY, java.util.function.IntUnaryOperator artwork,
                       boolean differences, List<ScreenRectangle> regions) {
        var settings = TableSettings.get();
        boolean headerShown = !immersive && settings.show(TableSettings.Information.ROUND_STATUS)
            && (settings.show(TableSettings.Information.ROUND) || settings.show(TableSettings.Information.REMAINING));
        int informationBottom = 0;
        if (headerShown) {
            Component round = settings.show(TableSettings.Information.ROUND)
                ? state.indicator() == null ? state.roundLabel() : state.indicator().title() : Component.empty();
            Component remaining = settings.show(TableSettings.Information.REMAINING)
                ? Component.translatable("ui.mchjong.remaining.short", state.remaining()) : Component.empty();
            int header = Math.min(seatedHeaderWidth(width), Math.max(font.width(round), font.width(remaining)) + 14);
            MahjongUi.panel(g, 8, 6, header, RiichiHud.HEADER_HEIGHT);
            var headerBox = new ScreenRectangle(8, 6, header, RiichiHud.HEADER_HEIGHT);
            occupied.add(headerBox);
            if (regions != null) regions.add(headerBox);
            informationBottom = headerBox.bottom();
            MahjongUi.text(g, font, round, 14, 12, header - 14, MahjongUi.TEXT, false, true);
            MahjongUi.text(g, font, remaining, 14, 22, header - 14, MahjongUi.MUTED, false, true);
        } else if (!immersive && settings.showRemainingWithoutHeader() && state.remaining() >= 0) {
            var remaining = seatedRemaining(font, g, width, state.remaining());
            occupied.add(remaining);
            if (regions != null) regions.add(remaining);
            informationBottom = remaining.bottom();
        }
        boolean visible = settings.show(TableSettings.Information.SEAT_CARDS) && (settings.show(TableSettings.Information.NAMES)
            || settings.show(TableSettings.Information.POINTS)
            || settings.show(TableSettings.Information.WINDS)
            || settings.show(TableSettings.Information.STATUS) || settings.show(TableSettings.Information.MELDS)
            || settings.show(TableSettings.Information.RANKS));
        for (int seat = 0; visible && seat < state.players(); seat++) {
            var p = state.seats().get(seat); var member = room.seats().get(seat);
            int w = (width - 16 - (state.players() - 1) * 4) / state.players(), x = 8 + seat * (w + 4), y = RiichiHud.CARD_TOP;
            var meldLayouts = immersive ? p.meldLayouts(seat, state.viewerSeat(), state.players()) : p.meldLayouts(seat);
            int meldWidth = settings.show(TableSettings.Information.MELDS) ? RiichiHud.summaryMeldWidth(meldLayouts, w - 10) : 0;
            boolean summary = !meldLayouts.isEmpty() && settings.show(TableSettings.Information.MELDS);
            int h = RiichiHud.seatedCardHeight(summary, meldWidth);
            int side = TableBoard.side(seat, state.viewerSeat(), state.players());
            if (immersive) { var rect = TableCanvas.card(side);
                x = rect.left(); y = rect.top(); w = rect.width(); h = rect.height(); }
            boolean turn = seat == state.turn() && settings.show(TableSettings.Information.TURN);
            boolean disconnected = member.presence() == PlayerPresence.DISCONNECTED;
            if (!immersive) surface(g, x, y, w, h, false, seat == state.viewerSeat(), turn);
            var cardBox = new ScreenRectangle(x, y, w, h);
            occupied.add(cardBox);
            if (regions != null) regions.add(cardBox);
            Component name = settings.show(TableSettings.Information.NAMES)
                ? member.participant().bot() && !member.participant().entityBot()
                    ? Component.translatable("ui.mchjong.bot.short", seat + 1)
                    : RoomMembers.name(member.participant().name()) : Component.empty();
            if (immersive) {
                Component label = settings.panelText == TableSettings.PanelText.VIEWER
                    ? TableBoard.panelSeatLabel(state, settings, seat, differences) : Component.empty();
                immersiveSeat(g, font, new ScreenRectangle(x, y, w, h), name, label, disconnected ? MahjongUi.NEGATIVE : MahjongUi.TEXT,
                    seat == state.viewerSeat(), turn, side == 2, (px, py, size) -> PlayerPortrait.draw(g, member.participant(), px, py, size));
            } else {
            int inset = settings.show(TableSettings.Information.NAMES) ? PlayerPortrait.draw(g, member.participant(), x + 5, y + 2, 10) : 0;
            boolean badge = settings.show(ClientVariantDefinitions.get(p.variant()).seatBadge());
            Component score = badge && state.indicator() != null ? state.indicator().seats().get(seat) : Component.empty();
            if (settings.show(TableSettings.Information.POINTS)) score = score.copy()
                .append(score.getString().isEmpty() ? "" : " ").append(TablePointDisplay.component(state, seat, differences));
            int color = disconnected ? MahjongUi.NEGATIVE : MahjongUi.TEXT;
            text(font, g, name, x + 5 + inset, y + 3, w - inset - 18, color, 1);
            text(font, g, score, x + 5, y + 12, w - 10, disconnected ? MahjongUi.NEGATIVE : turn ? MahjongUi.ACCENT : MahjongUi.MUTED, 1);
            if (summary) {
                if (meldWidth == 0) MahjongUi.text(g, font, CountedText.of("ui.mchjong.meld_groups", 0, meldLayouts.size()), x + 5, y + 23, w - 10, MahjongUi.MUTED, false);
                else { int mx = x + 5; for (var meld : meldLayouts) { TileGui.meldArtwork(g, meld, mx, y + 25, meldWidth, 0, preset, material, back, backPreset, artwork); mx += TileGui.meldWidth(meld, meldWidth) + 2; } }
            }
            }
            if (member.presence() == PlayerPresence.AWAY) g.outline(x + w - 12, y + 20, 6, 6, MahjongUi.MUTED);
            if (disconnected) g.fill(x + w - 12, y + 20, x + w - 6, y + 26, MahjongUi.NEGATIVE);
            if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h) {
                Component hover = RoomMembers.name(member.participant().name()).copy().append("\n").append(TableResultState.points(p.variant(), p.points()))
                    .append("\n").append(statuses.get(seat));
                if (settings.show(TableSettings.Information.RANKS)) hover = hover.copy().append("\n").append(Component.translatable("ui.mchjong.rank", 1 + state.seats().stream().filter(other -> other.points() > p.points()).count()));
                if (member.presence() != PlayerPresence.SEATED) hover = hover.copy().append("\n").append(RoomMembers.presence(member.presence()));
                if (immersive) {
                    var mc = net.minecraft.client.Minecraft.getInstance();
                    var c = new TableCanvas(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), true);
                    g.setTooltipForNextFrame(font, font.split(hover, 260), c.screenX(mouseX, 1), c.screenY(mouseY, 1));
                } else g.setTooltipForNextFrame(font, font.split(hover, 260), mouseX, mouseY);
            }
        }
        if (!immersive && visible) occupied.add(seatedCardsBand(width));
        // Immersive, the river outlines the focused discard itself. A robbable kong is not in the river.
        if (room.exitVote() == null && state.focus() != null
            && ((!immersive || robbableKong(state)) && settings.show(TableSettings.Information.FOCUS) || !settings.showRiver)) {
            float scale = TableCanvas.interfaceScale(immersive);
            var label = Component.translatable("ui.mchjong.focus");
            int preferred = immersive ? (visible ? TableCanvas.card(1).bottom() : 0) + Math.round(4 * scale)
                : visible ? 84 : informationBottom + 4;
            int badge = Math.round(17 * scale);
            var bounds = TableStatusLayout.focus(width, height, Math.round((font.width(label) + 27) * scale),
                badge, Math.round(4 * scale), preferred, occupied);
            if (bounds == null || bounds.width() < 22 * scale) return;
            int x = bounds.left(), y = bounds.top(), span = bounds.width();
            MahjongUi.groove(g, x, y, span, badge);
            occupied.add(bounds);
            if (regions != null) regions.add(bounds);
            text(font, g, label, Math.round(x + 4 * scale), Math.round(y + 5 * scale), Math.round(span - 22 * scale), MahjongUi.ACCENT, scale);
            TileGui.tileArtwork(g, state.focus().tile(), Math.round(x + span - 15 * scale), Math.round(y + scale), Math.round(9 * scale), false, false, false, false, 0, preset, material, back, backPreset, artwork);
        }
    }
}
