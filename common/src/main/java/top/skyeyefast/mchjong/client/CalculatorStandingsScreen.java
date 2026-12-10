package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.CalculatorStandings;
import top.skyeyefast.mchjong.engine.HongKongDefinition;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Overtake;
import top.skyeyefast.mchjong.engine.Requirement;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;
import top.skyeyefast.mchjong.engine.SichuanRules;
import top.skyeyefast.mchjong.engine.ZungJungDefinition;

/**
 * Every seat's points, editable, and the smallest win that lifts the calculator's seat above each player ahead under
 * the calculator's variant, rules and situation. Edits are kept in the calculator's points.
 */
final class CalculatorStandingsScreen extends Screen implements TableChildScreen {
    private static final int GAP = 6, PAD = 6, COLUMN_GAP = 12, SEAT_HEIGHT = 40, HEADER = 14, ROW = 24;

    private record Hit(int x, int y, int width, int height, Component tooltip) {
        boolean contains(double px, double py) { return px >= x && px < x + width && py >= y && py < y + height; }
    }

    private final CalculatorScreen parent;
    private final List<MahjongEditBox> boxes = new ArrayList<>();
    private final List<Hit> hits = new ArrayList<>();
    private List<Overtake> overtakes = List.of();
    private boolean reloading, bigTitle;
    private int panelX, panelY, panelWidth, panelHeight, left, span, titleRoom, seatWidth, seatsTop, tableTop;

    CalculatorStandingsScreen(CalculatorScreen parent) {
        super(parent.text("calculator.mchjong.standings"));
        this.parent = parent;
        recompute();
    }

    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}
    @Override public void onClose() { minecraft.setScreen(parent); }

    @Override protected void init() {
        int margin = MahjongUi.PANEL_MARGIN;
        panelWidth = Math.min(width - 2 * margin, 560 + 2 * MahjongUi.INSET);
        panelHeight = Math.min(height - 2 * margin, 360);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        left = panelX + MahjongUi.INSET;
        span = panelWidth - 2 * MahjongUi.INSET;
        int footer = panelY + panelHeight - MahjongUi.INSET - 20;

        titleRoom = span;
        if (parent.livePoints() != null) {
            var load = parent.text("calculator.mchjong.standings.load");
            int loadWidth = font.width(load) + 16;
            titleRoom = span - loadWidth - 8;
            addRenderableWidget(MahjongButton.create(load, ignored -> reload())
                .bounds(left + span - loadWidth, panelY + MahjongUi.INSET - 3, loadWidth, 18).build());
        }
        bigTitle = font.width(title) * 2 <= titleRoom;

        int seats = parent.seats();
        seatsTop = panelY + MahjongUi.INSET + 24;
        seatWidth = (span - GAP * (seats - 1)) / seats;
        boxes.clear();
        for (int seat = 0; seat < seats; seat++) {
            int x = left + seat * (seatWidth + GAP), index = seat;
            var field = new MahjongEditBox(font, x + PAD, seatsTop + 15, seatWidth - 2 * PAD, 20, seatName(seat));
            field.setMaxLength(12);
            field.setFilter(value -> value.matches("-?[0-9]*"));
            field.setValue(Long.toString(parent.points().get(seat)));
            field.setResponder(value -> edit(index, value));
            boxes.add(addRenderableWidget(field));
        }
        tableTop = seatsTop + SEAT_HEIGHT + GAP + 2;

        var back = Component.translatable("gui.back");
        int backWidth = Math.max(80, font.width(back) + 24);
        addRenderableWidget(MahjongButton.create(back, ignored -> onClose())
            .bounds(left + span - backWidth, footer, backWidth, 20).build().primary());
    }

    private static Component seatName(int seat) {
        return Component.translatable("calculator.mchjong.seat",
            Component.translatable("wind.mchjong." + CalculatorScreen.WINDS.get(seat)));
    }

    /** A field that does not hold a number yet, such as an empty one or a lone minus sign, keeps the seat's points. */
    private void edit(int seat, String value) {
        if (reloading) return;
        try {
            parent.points().set(seat, Long.parseLong(value));
        } catch (NumberFormatException ignored) {
            return;
        }
        recompute();
    }

    private void reload() {
        var live = parent.livePoints();
        if (live == null) return;
        reloading = true;
        for (int seat = 0; seat < live.size(); seat++) {
            parent.points().set(seat, live.get(seat));
            boxes.get(seat).setValue(Long.toString(live.get(seat)));
        }
        reloading = false;
        recompute();
    }

    private void recompute() {
        overtakes = CalculatorStandings.overtakes(parent.variant(), parent.rules(), List.copyOf(parent.points()), parent.situation());
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.panel(graphics, panelX, panelY, panelWidth, panelHeight);
        if (bigTitle) MahjongUi.big(graphics, font, title, left, panelY + MahjongUi.INSET - 2, MahjongUi.TEXT, 2, -1);
        else cell(graphics, title, left, panelY + MahjongUi.INSET + 2, titleRoom, MahjongUi.TEXT, null);

        int owner = parent.owner();
        for (int seat = 0; seat < parent.seats(); seat++) {
            int x = left + seat * (seatWidth + GAP);
            if (seat == owner) MahjongUi.ownGroove(graphics, x, seatsTop, seatWidth, SEAT_HEIGHT);
            else MahjongUi.groove(graphics, x, seatsTop, seatWidth, SEAT_HEIGHT);
            cell(graphics, seatName(seat), x + PAD, seatsTop + 4, seatWidth - 2 * PAD, seat == owner ? MahjongUi.ACCENT : MahjongUi.MUTED, null);
        }

        if (overtakes.isEmpty()) {
            var leading = parent.text("calculator.mchjong.standings.leading");
            MahjongUi.text(graphics, font, leading, left, tableTop + HEADER + (ROW - 8) / 2, span, MahjongUi.MUTED, true, true);
        } else renderTable(graphics);

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        for (var hit : hits) if (hit.contains(mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, font.split(hit.tooltip(), Math.min(360, width - 24)), mouseX, mouseY);
            break;
        }
    }

    /**
     * The seat and gap columns fit their widest entry; the three ways of winning share the rest equally. A header too
     * wide for its column takes up to three lines, and the headers share their bottom line.
     */
    private void renderTable(GuiGraphicsExtractor graphics) {
        // The seat column needs no caption: its entries name the seats.
        var headers = List.<Component>of(Component.empty(), parent.text("calculator.mchjong.standings.gap"),
            parent.text("calculator.mchjong.standings.direct"), parent.text("calculator.mchjong.standings.other"),
            parent.text("calculator.mchjong.standings.self_draw"));
        int seatColumn = 0, gapColumn = font.width(headers.get(1));
        for (var entry : overtakes) {
            seatColumn = Math.max(seatColumn, font.width(seatName(entry.seat())));
            gapColumn = Math.max(gapColumn, font.width(Long.toString(entry.gap())));
        }
        int inner = span - 2 * PAD;
        seatColumn = Math.min(seatColumn, inner / 5);
        gapColumn = Math.min(gapColumn, inner / 5);
        int rest = inner - seatColumn - gapColumn - 4 * COLUMN_GAP, each = rest / 3;
        int[] widths = { seatColumn, gapColumn, each, each, rest - 2 * each };
        int[] xs = new int[widths.length];
        xs[0] = left + PAD;
        for (int i = 1; i < xs.length; i++) xs[i] = xs[i - 1] + widths[i - 1] + COLUMN_GAP;

        int lines = 1;
        for (int i = 0; i < headers.size(); i++) lines = Math.max(lines, Math.min(3, font.split(headers.get(i), widths[i]).size()));
        for (int i = 0; i < headers.size(); i++) {
            var split = font.split(headers.get(i), widths[i]);
            if (split.size() > 3) {
                cell(graphics, headers.get(i), xs[i], tableTop + 2 + (lines - 1) * 10, widths[i], MahjongUi.MUTED, null);
                continue;
            }
            for (int line = 0; line < split.size(); line++)
                graphics.text(font, split.get(line), xs[i], tableTop + 2 + (lines - split.size() + line) * 10, MahjongUi.MUTED, true);
        }
        int rowsTop = tableTop + lines * 10 + 4;
        for (int r = 0; r < overtakes.size(); r++) {
            var entry = overtakes.get(r);
            int y = rowsTop + r * (ROW + 4), textY = y + (ROW - 8) / 2;
            MahjongUi.groove(graphics, left, y, span, ROW);
            cell(graphics, seatName(entry.seat()), xs[0], textY, widths[0], MahjongUi.TEXT, null);
            cell(graphics, Component.literal(Long.toString(entry.gap())), xs[1], textY, widths[1], MahjongUi.TEXT, null);
            requirement(graphics, entry.direct(), false, xs[2], textY, widths[2]);
            requirement(graphics, entry.other(), false, xs[3], textY, widths[3]);
            requirement(graphics, entry.selfDraw(), true, xs[4], textY, widths[4]);
        }
    }

    private void requirement(GuiGraphicsExtractor graphics, Requirement requirement, boolean selfDraw, int x, int y, int width) {
        if (requirement == null) {
            cell(graphics, parent.text("calculator.mchjong.standings.impossible"), x, y, width, MahjongUi.DISABLED, null);
            return;
        }
        var gain = Component.translatable("calculator.mchjong.standings.gain",
            (requirement.gain() > 0 ? "+" : "") + requirement.gain());
        // Below the limits, a Riichi requirement is the payment that suffices, which hands of several han and fu reach.
        boolean payment = parent.variant() == MahjongVariant.RIICHI && requirement.limit() == null;
        var more = !payment ? gain : Component.translatable("ui.mchjong.han_fu", requirement.units(), requirement.fu())
            .append("\n").append(gain);
        cell(graphics, payment ? payment(requirement, selfDraw) : value(requirement), x, y, width, MahjongUi.TEXT, more);
    }

    /** A Riichi payment as players quote it: the ron amount, or what a non-dealer and the dealer each pay on a tsumo. */
    private Component payment(Requirement requirement, boolean selfDraw) {
        var paid = requirement.paid();
        int owner = parent.owner();
        long most = paid.stream().mapToLong(Long::longValue).max().orElse(0);
        if (!selfDraw) return Component.literal(Long.toString(most));
        if (owner == 0) return Component.translatable("calculator.mchjong.standings.tsumo_all", most);
        long nonDealer = 0;
        for (int seat = 1; seat < paid.size(); seat++) if (seat != owner) nonDealer = Math.max(nonDealer, paid.get(seat));
        return Component.translatable("calculator.mchjong.standings.tsumo_split", nonDealer, paid.getFirst());
    }

    /** Draws {@code text} cut to {@code width}; hovering shows the whole text when it was cut, then {@code more}. */
    private void cell(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int color, Component more) {
        MahjongUi.text(graphics, font, text, x, y, width, color, false, true);
        boolean cut = font.width(text) > width;
        var tooltip = !cut ? more : more == null ? text : text.copy().append("\n").append(more);
        if (tooltip != null) hits.add(new Hit(x, y - 4, width, 16, tooltip));
    }

    /** The hand value in the variant's own unit, or a Riichi limit by its name. */
    private Component value(Requirement requirement) {
        var variant = parent.variant();
        int units = requirement.units();
        if (variant == MahjongVariant.RIICHI) return requirement.limit() == null
            ? Component.translatable("ui.mchjong.han_fu", units, requirement.fu())
            : Component.translatable(ScoreAnnouncements.SUBTITLES.get(requirement.limit()));
        if (variant == MahjongVariant.MCR) return McrTableAdapter.total(units);
        if (variant == MahjongVariant.SICHUAN) return SichuanTableAdapter.total(units, ((SichuanRules) parent.rules()).value(units));
        if (variant == MahjongVariant.TAIWAN) return Component.translatable("taiwan.mchjong.tai", units);
        if (variant == HongKongDefinition.HONG_KONG) return HongKongTableAdapter.faan(units);
        if (variant == ZungJungDefinition.ZUNG_JUNG) return ZungJungTableAdapter.points(units);
        throw new IllegalStateException("Unknown calculator variant");
    }
}
