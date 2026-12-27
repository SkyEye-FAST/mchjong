package top.skyeyefast.mchjong.client;


import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

/** A single-screen settlement, with a winner selector for multiple ron and no scroll viewport. */
public final class TableResults extends AbstractWidget {
    public enum Page { HAND, POINTS, MATCH, PAYMENTS, STAKES }
    private static final int TEXT = MahjongUi.TEXT, MUTED = MahjongUi.MUTED, GOLD = MahjongUi.ACCENT;
    private final Font font;
    private TableResultState view;
    private final TableResultState source;
    private final List<List<TableResultState.Row>> receipts;
    private final TileFacePreset preset;
    private final TileAppearance appearance;
    private final Page page;
    private final long started;
    private final float contentScale;
    private int winner;
    private ResultReadout readout;
    private int paymentPage;
    private java.util.function.IntUnaryOperator artwork = TileMesh::face;
    private java.util.function.IntFunction<java.util.UUID> participantId = seat -> null;
    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> awardHits = new ArrayList<>();
    private int helpRow;
    private float receiptScale = 1;
    private float receiptX;
    private float receiptY;
    private record Hit(int x, int y, int width, int height, Component text) {
        boolean contains(double px, double py) { return px >= x && px < x + width && py >= y && py < y + height; }
    }

    public TableResults(Font font, RiichiView view, TileFacePreset preset, TileMaterial material, DyeColor dye,
                        int x, int y, int width, int height, int winner, Page page, long started, float contentScale) {
        this(font, view, preset, material, dye, TileBackPresets.DEFAULT, x, y, width, height, winner, page, started, contentScale);
    }

    public TableResults(Font font, RiichiView view, TileFacePreset preset, TileMaterial material, DyeColor dye,
                        net.minecraft.resources.Identifier backPreset,
                        int x, int y, int width, int height, int winner, Page page, long started, float contentScale) {
        this(font, TableResultState.riichi(view), preset, material, dye, backPreset, x, y, width, height, winner, page, started, contentScale);
    }

    TableResults(Font font, TableResultState view, TileFacePreset preset, TileMaterial material, DyeColor dye,
                 net.minecraft.resources.Identifier backPreset, int x, int y, int width, int height,
                 int winner, Page page, long started, float contentScale) {
        this(font, view, preset, TileAppearance.uniform(material, dye, backPreset), x, y, width, height, winner, page, started, contentScale);
    }

    TableResults(Font font, TableResultState view, TileFacePreset preset, TileAppearance appearance,
                 int x, int y, int width, int height, int winner, Page page, long started, float contentScale) {
        super(x, y, width, height, view.heading());
        this.font = font; this.source = view; this.view = view.withViewer(view.viewerSeat()); this.receipts = view.wins().stream().map(TableResultState.Win::rows).toList();
        this.preset = preset; this.appearance = appearance;
        this.page = page; this.started = started; this.contentScale = contentScale;
        this.winner = Math.clamp(winner, 0, Math.max(0, view.wins().size() - 1));
    }

    public TableResults(Font font, RiichiView view, TileFacePreset preset, int x, int y, int width, int height,
                        int winner, Page page, long started, float contentScale) {
        this(font, view, preset, TileMaterial.BONE, null, x, y, width, height, winner, page, started, contentScale);
    }

    public TableResults readout(ResultReadout value) { readout = value; return this; }

    TableResults artwork(java.util.function.IntUnaryOperator value) { artwork = value; return this; }
    TableResults participantIds(java.util.function.IntFunction<java.util.UUID> value) { participantId = value; return this; }
    void setViewer(int viewer) { view = source.withViewer(viewer); }
    public int selectedWinner() { return readout != null && !readout.complete() ? readout.winner() : winner; }
    public TileMaterial material() { return appearance.opaque().material(); }
    public DyeColor dye() { return appearance.opaque().back(); }
    public static boolean available(RiichiView view) {
        return view.phase() == RiichiView.Phase.HAND_END || view.phase() == RiichiView.Phase.MATCH_END;
    }

    @Override public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        winner = selectedWinner();
        hits.clear(); awardHits.clear();
        int x = getX(), y = getY();
        if (isFocused()) graphics.outline(x - 2, y - 2, width + 4, height + 4, MahjongUi.BRASS);
        int contentWidth = (int) (width / contentScale), contentHeight = (int) (height / contentScale);
        int contentMouseX = (int) Math.floor((mouseX - x) / contentScale);
        int contentMouseY = (int) Math.floor((mouseY - y) / contentScale);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(contentScale, contentScale);
        renderContent(graphics, contentWidth, contentHeight);
        var tooltips = new ArrayList<>(awardHits); tooltips.addAll(hits);
        for (Hit hit : tooltips) if (hit.contains(contentMouseX, contentMouseY)) {
            graphics.setTooltipForNextFrame(font, font.split(awardHits.contains(hit) ? RuleHelp.hover(hit.text()) : hit.text(), Math.min(360, contentWidth - 24)), contentMouseX, contentMouseY);
            break;
        }
        graphics.pose().popMatrix();
    }

    /** The page's content on the felt of the surrounding panel; the page tabs already name the page. */
    private void renderContent(GuiGraphicsExtractor graphics, int width, int height) {
        switch (page) {
            case STAKES -> stakes(graphics, width, height);
            case PAYMENTS -> payments(graphics, width, height);
            case MATCH -> standings(graphics, 0, 0, width, height);
            case POINTS -> {
                int top = view.wins().isEmpty() ? (height < 140 ? 12 : 24) : 0;
                if (top > 0) MahjongUi.big(graphics, font, getMessage(), 0, 0, TEXT, top / 12, -1);
                pointChanges(graphics, top, width, height - top);
            }
            case HAND -> {
                int top = 0;
                if (view.wins().size() > 1) {
                    int tabWidth = Math.min(110, width / view.wins().size());
                    for (int i = 0; i < view.wins().size(); i++) {
                        int seat = view.wins().get(i).seat();
                        boolean chosen = i == winner;
                        MahjongUi.tile(graphics, i * tabWidth, 2, tabWidth - 4, 18, chosen ? MahjongUi.Style.TILE : MahjongUi.Style.DOWN,
                            chosen, false, false);
                        var style = chosen ? MahjongUi.Style.TILE : MahjongUi.Style.DOWN;
                        MahjongUi.text(graphics, font, view.name(seat), i * tabWidth + 6, MahjongUi.faceCenter(2, 18, chosen),
                            tabWidth - 16, style.caption(), false, style.shadow());
                    }
                    top = 26;
                }
                int body = height - top;
                if (view.wins().isEmpty()) {
                    int heading = body < 120 ? 12 : 24;
                    MahjongUi.big(graphics, font, getMessage(), 0, top, TEXT, heading / 12, -1);
                    if (view.drawWaits().isEmpty()) drawHands(graphics, 0, top + heading, width, body - heading);
                    else exhaustiveHands(graphics, top + heading, width, body - heading);
                    return;
                }
                // Shrink the tiles, then tighten the receipt's rows, then shrink the tiles further, before scaling the
                // whole receipt, which would blur the pixel font.
                int maxTile = 30, rowHeight = 13, needed;
                while ((needed = winningHand(null, width, maxTile, rowHeight)) > body) {
                    if (maxTile > 20) maxTile -= 2;
                    else if (rowHeight > 10) rowHeight--;
                    else if (maxTile > 12) maxTile -= 2;
                    else break;
                }
                float scale = Math.min(1f, body / (float) Math.max(1, needed));
                // A frame taller than the hand needs keeps the hand in its middle rather than at the top.
                receiptScale = scale; receiptX = (width - width * scale) / 2; receiptY = top + Math.max(0, (body - needed * scale) / 2);
                graphics.pose().pushMatrix();
                graphics.pose().translate(receiptX, receiptY);
                graphics.pose().scale(scale, scale);
                winningHand(graphics, width, maxTile, rowHeight);
                graphics.pose().popMatrix();
            }
        }
    }

    /** Washizu mahjong team stakes before and after the hand, this hand's charges, and any series outcome. */
    private void stakes(GuiGraphicsExtractor graphics, int width, int height) {
        var washizu = view.washizu();
        if (washizu == null) return;
        Component series = RiichiHud.washizuSeries(washizu);
        var outcomeLines = washizu.outcome() == RiichiView.Washizu.Outcome.NONE
            ? List.<FormattedCharSequence>of() : font.split(washizuOutcome(washizu), Math.max(40, width - 16));
        int outcomeHeight = 10 + outcomeLines.size() * 10;
        // Below the title: plaques, the outcome, and a charges groove tall enough for every charge row.
        int rows = Math.max(1, washizu.charges().size());
        int below = 52 + (outcomeLines.isEmpty() ? 0 : outcomeHeight + 6) + 21 + 13 * rows;
        int largestStake = Math.max(washizu.challengerInitial(), washizu.defenderInitial());
        int labelWidth = Math.max(font.width(Component.translatable("washizu.mchjong.stake_before", largestStake)),
            font.width(Component.translatable("washizu.mchjong.stake_after", largestStake, largestStake)));
        boolean compact = (width - 6) / 2 - 12 < labelWidth || 14 + below > height;
        int titleScale = !compact && width >= 340 && 22 + below <= height ? 2 : 1;
        MahjongUi.big(graphics, font, series, 0, 0, TEXT, titleScale, -1);
        int y = 8 * titleScale + (compact ? 4 : 6);
        int gap = compact ? 2 : 6;
        int cardWidth = compact ? width : (width - gap) / 2;
        int cardHeight = compact ? 16 : 46;
        var teams = RiichiView.Washizu.Team.values();
        for (int index = 0; index < teams.length; index++) {
            var team = teams[index];
            boolean own = team == RiichiView.Washizu.Team.CHALLENGER
                ? view.viewerSeat() == 0 || view.viewerSeat() == 1
                : view.viewerSeat() == 2 || view.viewerSeat() == 3;
            int cx = compact ? 0 : index * (cardWidth + gap);
            int cy = compact ? y + index * (cardHeight + gap) : y;
            MahjongUi.plaque(graphics, cx, cy, cardWidth, cardHeight, own, 1f);
            long charged = washizu.charges().stream()
                .filter(charge -> charge.team() == team)
                .mapToLong(RiichiView.Washizu.Charge::amount)
                .sum();
            int initial = team == RiichiView.Washizu.Team.CHALLENGER ? washizu.challengerInitial() : washizu.defenderInitial();
            int after = team == RiichiView.Washizu.Team.CHALLENGER ? washizu.challengerRemaining() : washizu.defenderRemaining();
            var before = Component.translatable("washizu.mchjong.stake_before", after + charged);
            int pad = 6, innerWidth = cardWidth - 2 * pad;
            int textY = cy + (compact ? 4 : pad);
            int amountWidth = 0;
            if (charged > 0) {
                Component delta = Component.literal("-" + charged);
                amountWidth = font.width(delta) + 4;
                graphics.text(font, delta, cx + cardWidth - pad - font.width(delta), textY, MahjongUi.NEGATIVE, true);
            }
            if (compact) {
                line(graphics, RiichiHud.washizuStake(washizu, team), pad, textY, innerWidth - amountWidth,
                    after == 0 ? MahjongUi.NEGATIVE : TEXT);
                hits.add(new Hit(cx, cy, cardWidth, cardHeight, before));
                continue;
            }
            line(graphics, RiichiClientDefinition.washizuTeam(team), cx + pad, textY, innerWidth - amountWidth, TEXT);
            line(graphics, before, cx + pad, y + 19, innerWidth, MUTED);
            line(graphics, Component.translatable("washizu.mchjong.stake_after", after, initial), cx + pad, y + 31, innerWidth,
                after == 0 ? MahjongUi.NEGATIVE : TEXT);
        }
        y += (cardHeight + gap) * (compact ? teams.length : 1);
        if (!outcomeLines.isEmpty()) {
            if (!compact) MahjongUi.groove(graphics, 0, y, width, outcomeHeight);
            for (int i = 0; i < outcomeLines.size(); i++) {
                graphics.text(font, outcomeLines.get(i), 8, y + (compact ? 1 : 6) + i * 10, GOLD, true);
            }
            y += compact ? outcomeLines.size() * 10 + 2 : outcomeHeight + 6;
        }
        int chargesHeight = height - y;
        MahjongUi.groove(graphics, 0, y, width, chargesHeight);
        boolean heading = chargesHeight >= 21 + 13 * rows;
        if (heading) line(graphics, Component.translatable("washizu.mchjong.charges_heading"), 8, y + 6, width - 16, MUTED);
        int rowY = y + (heading ? 20 : 4);
        if (washizu.charges().isEmpty()) {
            line(graphics, Component.translatable("washizu.mchjong.charges_none"), 8, rowY, width - 16, MUTED);
        } else {
            for (var charge : washizu.charges()) {
                if (rowY + 8 > height) break;
                Component amount = Component.literal("-" + charge.amount());
                int amountWidth = font.width(amount);
                line(graphics, washizuCharge(charge), 8, rowY, width - 24 - amountWidth, TEXT);
                graphics.text(font, amount, width - 8 - amountWidth, rowY, MahjongUi.NEGATIVE, true);
                rowY += heading ? 13 : 11;
            }
        }
    }

    private static Component washizuCharge(RiichiView.Washizu.Charge charge) {
        Component reason = Component.translatable(charge.reason() == RiichiView.Washizu.Reason.DIRECT_TRANSFER
            ? "washizu.mchjong.charge.direct_transfer" : "washizu.mchjong.charge.end_of_hanchan");
        return Component.translatable("washizu.mchjong.charge.entry", RiichiClientDefinition.washizuTeam(charge.team()), reason);
    }

    private static Component washizuOutcome(RiichiView.Washizu washizu) {
        if (washizu.outcome() == RiichiView.Washizu.Outcome.DEFENDER) return Component.translatable("washizu.mchjong.outcome.defender");
        return Component.translatable(washizu.defenderRemaining() == 0
            ? "washizu.mchjong.outcome.challenger" : "washizu.mchjong.outcome.challenger_survived");
    }

    /** Payment lines on one groove that takes the page; the list pages when it is longer than the groove. */
    private void payments(GuiGraphicsExtractor graphics, int width, int height) {
        MahjongUi.groove(graphics, 0, 0, width, height);
        int rows = Math.max(1, (height - 24) / 14);
        paymentPage = Math.min(paymentPage, Math.max(0, (view.payments().size() - 1) / rows));
        for (int i = paymentPage * rows; i < Math.min(view.payments().size(), (paymentPage + 1) * rows); i++)
            line(graphics, view.payments().get(i), 8, 6 + (i % rows) * 14, width - 16, TEXT);
        int pages = Math.max(1, (view.payments().size() + rows - 1) / rows);
        if (pages > 1) {
            String pageText = (paymentPage + 1) + " / " + pages;
            graphics.text(font, pageText, width - 8 - font.width(pageText), height - 14, MUTED, true);
        }
    }

    /**
     * One winning hand: the winner and how the hand was won with the indicators at their right, the tiles touching on
     * the felt at most {@code maxTile} wide, then the scoring rows {@code rowHeight} apart on a paper receipt at the
     * left and the points and grade seal at the right. Measures only when {@code graphics} is null and returns the height.
     */
    private int winningHand(GuiGraphicsExtractor graphics, int span, int maxTile, int rowHeight) {
        var win = view.wins().get(winner);
        var player = view.seats().get(win.seat());
        boolean named = view.wins().size() == 1;
        boolean scored = readout == null || readout.scoredAt(winner) >= 0;

        int indicatorWidth = 0;
        if (win.tile() >= 0) {
            int dora = indicators(null, 0, 0, false), ura = indicators(null, 0, 0, true);
            indicatorWidth = dora + (dora > 0 && ura > 0 ? 12 : 0) + ura;
            int x = span - indicatorWidth;
            x += indicators(graphics, x, named ? 4 : 0, false) + (dora > 0 && ura > 0 ? 12 : 0);
            indicators(graphics, x, named ? 4 : 0, true);
        }
        int textSpan = span - indicatorWidth - (indicatorWidth > 0 ? 12 : 0);
        int y;
        if (named) {
            int face = 26;
            if (graphics != null && player.occupied()) {
                PlayerPortrait.draw(graphics, participantId.apply(win.seat()), player.entityBot(), player.bot(), player.name().getString(), 1, 1, face);
            }
            MahjongUi.big(graphics, font, view.name(win.seat()), face + 9, 0, TEXT, 2, -1);
            text(graphics, accentArguments(win.source()), face + 10, 19, textSpan - face - 10, MUTED);
            y = 34;
        } else {
            text(graphics, accentArguments(win.source()), 0, 2, textSpan, MUTED);
            y = 16;
        }

        if (win.tile() >= 0 && player.exposed()) {
            var hand = new ArrayList<>(player.hand());
            hand.remove(Integer.valueOf(win.tile()));
            hand.add(win.tile());
            int tileWidth = maxTile;
            while (tileWidth > 5 && handWidth(hand.size(), player, win.seat(), tileWidth, true) > span - 16) tileWidth--;
            // The concealed tiles share the melds' proportions, which are the variant's own.
            var dimensions = TileDimensions.of(player.variant());
            int tileHeight = Math.round(tileWidth * dimensions.ratio());
            // The tiles stand with their body showing below the face, as in the hand on the table.
            int depth = Math.max(2, tileWidth / 8);
            // An added kan stacks a tile above the row; leave room above the hand only for that.
            int raise = raise(player, win.seat(), tileWidth);
            // The tiles stand on the felt itself, as they do on the table.
            int handHeight = raise + tileHeight + depth + 12;
            int tileY = y + 6 + raise, separation = separation(tileWidth), x = 8;
            for (int i = 0; i < hand.size(); i++) {
                boolean last = i == hand.size() - 1;
                if (last) x += separation;
                if (graphics != null) TileGui.tileArtwork(graphics, hand.get(i), x, tileY, tileWidth, false, false, last, false, depth,
                    preset, appearance, artwork, dimensions);
                x += tileWidth;
            }
            for (var meld : player.melds()) {
                x += separation;
                if (graphics != null) TileGui.meldArtwork(graphics, player.layout(meld, win.seat()), x, tileY, tileWidth, depth, preset, appearance, artwork);
                x += TileGui.meldWidth(player.layout(meld, win.seat()), tileWidth);
            }
            y += handHeight + 8;
        }

        // The receipt: one ivory slip as the background of all scoring rows, reserved in full from the first frame.
        var yaku = receipts.get(winner);
        int visible = readout == null ? yaku.size() : readout.visibleRows(winner);
        int receiptWidth = span * 56 / 100;
        boolean hasSubtotal = !win.score().getString().isEmpty();
        int receiptHeight = yaku.size() * rowHeight + (hasSubtotal ? 30 : 14);
        int top = y;
        if (graphics != null) MahjongUi.receipt(graphics, 0, top, receiptWidth, receiptHeight);
        int rowY = top + 7;
        boolean showMarks = TableSettings.get().show(TableSettings.Information.EXPLANATION_MARKS);
        for (int i = 0; i < yaku.size(); i++) {
            var row = yaku.get(i);
            Component value = row.badge();
            boolean current = readout != null && !readout.complete() && i == visible - 1;
            float reveal = readout == null ? 1 : UiMotion.progress(readout.rowShownAt(winner, i), 180);
            if (graphics != null && i < visible && reveal > 0.03f) {
                boolean help = RuleHelp.award(row.label()) != null;
                boolean mark = help && showMarks;
                int valueWidth = font.width(value), labelSpan = receiptWidth - 24 - valueWidth - (mark ? 16 : 0);
                if (help) {
                    int rowIndex = awardHits.size();
                    awardHits.add(new Hit(Math.round(receiptX), Math.round(receiptY + (rowY - 2) * receiptScale),
                        Math.max(1, Math.round(receiptWidth * receiptScale)), Math.max(1, Math.round(rowHeight * receiptScale)), row.label()));
                    if (isFocused() && helpRow == rowIndex)
                        graphics.outline(3, rowY - 3, receiptWidth - 6, rowHeight, MahjongUi.BRASS);
                }
                int ink = MahjongUi.fade(current ? MahjongUi.RED_INK : MahjongUi.INK, UiMotion.alpha(reveal));
                int labelWidth = Math.min(labelSpan, font.width(row.label()));
                MahjongUi.text(graphics, font, row.label(), 9, rowY, labelSpan, ink, false);
                if (!help && font.width(row.label()) > labelSpan) {
                    hits.add(new Hit(Math.round(receiptX + 9 * receiptScale), Math.round(receiptY + rowY * receiptScale),
                        Math.max(1, Math.round(labelSpan * receiptScale)), Math.max(1, Math.round(10 * receiptScale)), row.label()));
                }
                int leaderStart = 9 + labelWidth + 4;
                if (mark) {
                    int markColor = MahjongUi.fade(0xff8a7a62, UiMotion.alpha(reveal));
                    explanationMark(graphics, font, leaderStart + 4, rowY + 3, markColor);
                    leaderStart += 12;
                }
                MahjongUi.leader(graphics, leaderStart, rowY + 6, receiptWidth - 12 - valueWidth);
                graphics.text(font, value, receiptWidth - 9 - valueWidth, rowY, ink, false);
            }
            rowY += rowHeight;
        }
        if (graphics != null && hasSubtotal) {
            graphics.fill(7, rowY + 1, receiptWidth - 7, rowY + 2, 0xff6e604e);
            var totalLabel = Component.translatable("ui.mchjong.total");
            graphics.text(font, totalLabel, 9, rowY + 7, MahjongUi.INK, false);
            if (scored) {
                int scoreLeft = 9 + font.width(totalLabel) + 6;
                int maxScoreWidth = Math.max(0, receiptWidth - 9 - scoreLeft);
                int rawScoreWidth = font.width(win.score());
                int scoreWidth = Math.min(maxScoreWidth, rawScoreWidth);
                int scoreX = receiptWidth - 9 - scoreWidth;
                int scoreY = rowY + 7;
                MahjongUi.text(graphics, font, win.score(), scoreX, scoreY, scoreWidth, MahjongUi.RED_INK, false, false);
                if (rawScoreWidth > maxScoreWidth) {
                    hits.add(new Hit(Math.round(receiptX + scoreX * receiptScale), Math.round(receiptY + scoreY * receiptScale),
                        Math.max(1, Math.round(scoreWidth * receiptScale)), Math.max(1, Math.round(10 * receiptScale)), win.score()));
                }
            }
        }

        // Points as large words; the grade is a seal stamped beside them.
        int pointsX = receiptWidth + 16, rightWidth = span - pointsX;
        long gain = win.points() != null ? win.points()
            : win.seat() < view.deltas().size() ? view.deltas().get(win.seat()).longValue() : 0;
        int pointsScale = 3;
        while (pointsScale > 1 && points(null, gain, 0, 0, pointsScale) > rightWidth) pointsScale--;
        int pointsWidth = points(null, gain, 0, 0, pointsScale);
        var notes = win.notes();
        int notesHeight = notes.isEmpty() ? 0 : 2 + 11 * notes.size();
        var seal = win.grade().getString().isEmpty() ? null : GradeSeal.of(font.width(win.grade()), rightWidth, pointsWidth);
        int sealTop = top + 8 * pointsScale + notesHeight;
        if (scored) {
            points(graphics, gain, pointsX, top, pointsScale);
            for (int i = 0; i < notes.size(); i++) {
                int noteY = top + 8 * pointsScale + 4 + i * 11;
                text(graphics, notes.get(i), pointsX, noteY, rightWidth, MUTED);
                if (graphics != null && font.width(notes.get(i)) > rightWidth) {
                    hits.add(new Hit(Math.round(receiptX + pointsX * receiptScale), Math.round(receiptY + noteY * receiptScale),
                        Math.max(1, Math.round(rightWidth * receiptScale)), Math.max(1, Math.round(10 * receiptScale)), notes.get(i)));
                }
            }
            if (graphics != null && seal != null && (readout == null || readout.limitVisible(winner))) {
                float impact = readout == null ? 1 : UiMotion.progress(readout.limitShownAt(winner), 240);
                float animatedScale = 1 + 0.5f * (1 - UiMotion.easeOutBack(impact));
                MahjongUi.seal(graphics, font, win.grade(), pointsX + seal.x(), sealTop + seal.y(),
                    Math.min(animatedScale, seal.maxScale()), UiMotion.alpha(impact));
            }
        }
        int rightBottom = sealTop + (seal == null ? 4 : seal.height());
        return Math.max(top + receiptHeight, rightBottom) + 2;
    }

    record GradeSeal(int x, int y, int height, float maxScale) {
        static GradeSeal of(int textWidth, int columnWidth, int pointsWidth) {
            var extent = MahjongUi.sealExtent(textWidth);
            float maxScale = (float) Math.min(1.5, Math.max(1, columnWidth - 2) / extent.width());
            int halfWidth = Math.min(columnWidth / 2, (int) Math.ceil(extent.width() * maxScale / 2));
            int halfHeight = (int) Math.ceil(extent.height() * maxScale / 2);
            int x = Math.clamp(pointsWidth - 4, halfWidth, columnWidth - halfWidth);
            return new GradeSeal(x, 5 + halfHeight, 5 + 2 * halfHeight, maxScale);
        }
    }

    /**
     * A one-pixel 11x11 ring around {@code ?} centered near {@code (x, y)}, drawn at three quarters so it stays smaller
     * than the row's text. From a whole-unit origin, each of its pixels covers whole screen pixels at the default
     * interface size.
     */
    private static void explanationMark(GuiGraphicsExtractor graphics, Font font, int x, int y, int color) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(0.75f, 0.75f);
        int cx = 0, cy = 0;
        graphics.fill(cx - 1, cy - 5, cx + 2, cy - 4, color);
        graphics.fill(cx - 1, cy + 5, cx + 2, cy + 6, color);
        graphics.fill(cx - 5, cy - 1, cx - 4, cy + 2, color);
        graphics.fill(cx + 5, cy - 1, cx + 6, cy + 2, color);
        graphics.fill(cx - 3, cy - 4, cx - 1, cy - 3, color);
        graphics.fill(cx + 2, cy - 4, cx + 4, cy - 3, color);
        graphics.fill(cx - 3, cy + 4, cx - 1, cy + 5, color);
        graphics.fill(cx + 2, cy + 4, cx + 4, cy + 5, color);
        graphics.fill(cx - 4, cy - 3, cx - 3, cy - 1, color);
        graphics.fill(cx + 4, cy - 3, cx + 5, cy - 1, color);
        graphics.fill(cx - 4, cy + 2, cx - 3, cy + 4, color);
        graphics.fill(cx + 4, cy + 2, cx + 5, cy + 4, color);
        graphics.text(font, "?", cx - (font.width("?") - 1) / 2, cy - 3, color, false);
        graphics.pose().popMatrix();
    }

    /** How far the calls of a hand reach above their row at {@code tileWidth}, the same way they are drawn. */
    private static int raise(TableResultState.Seat player, int owner, int tileWidth) {
        int raise = 0;
        for (var meld : player.melds()) {
            var layout = player.layout(meld, owner);
            double scale = tileWidth / (double) layout.dimensions().width();
            for (var part : layout.parts()) {
                double depth = part.sideways() ? layout.dimensions().width() : layout.dimensions().height();
                raise = Math.max(raise, (int) -Math.round((part.z() + layout.dimensions().height() / 2.0 - depth / 2) * scale));
            }
        }
        return raise;
    }

    /** Space between the concealed tiles and the winning tile, and before each call. */
    private static int separation(int tileWidth) { return Math.max(3, tileWidth / 4); }

    private int handWidth(int tiles, TableResultState.Seat player, int owner, int tileWidth, boolean winningTile) {
        int separation = separation(tileWidth);
        return tiles * tileWidth + (winningTile ? separation : 0)
            + player.melds().stream().mapToInt(meld -> TileGui.meldWidth(player.layout(meld, owner), tileWidth) + separation).sum();
    }

    /** The dora or ura indicators after their label; returns the width, 0 when there are none. Measures when {@code graphics} is null. */
    private int indicators(GuiGraphicsExtractor graphics, int x, int y, boolean ura) {
        var tiles = ura ? view.wins().get(winner).ura() : view.wins().get(winner).indicators();
        if (tiles.isEmpty()) return 0;
        Component label = Component.translatable(ura ? "ui.mchjong.ura.short" : "ui.mchjong.dora.short");
        int labelWidth = font.width(label) + 5;
        if (graphics != null) {
            graphics.text(font, label, x, y + 8, MUTED, true);
            int depth = appearance.hasGlass() && appearance.hasOpaque() ? 2 : 0;
            for (int i = 0; i < tiles.size(); i++) {
                if (depth > 0) TileGui.tile3d(graphics, tiles.get(i), x + labelWidth + i * 16, y, 16, false, false, false, false, depth, preset, appearance);
                else TileGui.tile(graphics, tiles.get(i), x + labelWidth + i * 16, y, 16, false, false, false, false, preset, appearance);
            }
        }
        return labelWidth + tiles.size() * 16;
    }

    /** Hands and waits share one tile row; the waits stand apart in their own groove, as they float over the table. */
    private void exhaustiveHands(GuiGraphicsExtractor graphics, int y, int span, int available) {
        int count = view.seats().size(), row = available / count, height = row - Math.clamp(row - 20, 1, 4);
        int labelWidth = Math.clamp(span / 4, 76, 126);
        for (int seat = 0; seat < count; seat++) {
            var player = view.seats().get(seat);
            int top = y + seat * row;
            if (seat == view.viewerSeat()) MahjongUi.ownGroove(graphics, 0, top, span, height);
            else MahjongUi.groove(graphics, 0, top, span, height);
            int textY = top + Math.max(1, (height - 20) / 2);
            name(graphics, seat, view.name(seat), 8, textY, labelWidth - 14, TEXT);
            var waits = view.drawWaits().get(seat);
            graphics.text(font, player.status(), 8, textY + 11, waits.isEmpty() ? MUTED : MahjongUi.POSITIVE, true);
            if (!player.exposed()) continue;

            var dimensions = TileDimensions.of(player.variant());
            int tileWidth = 22, pad = waits.isEmpty() ? 0 : 3;
            int raise, depth, tileHeight;
            while (true) {
                raise = raise(player, seat, tileWidth);
                depth = Math.max(1, tileWidth / 8);
                tileHeight = Math.round(tileWidth * dimensions.ratio());
                int waitWidth = waits.isEmpty() ? 0 : 10 + waits.size() * tileWidth + 2 * pad;
                if (tileWidth <= 4 || Math.max(raise, pad) + tileHeight + depth + pad <= height - 4
                    && handWidth(player.hand().size(), player, seat, tileWidth, false) + waitWidth <= span - labelWidth - 8) break;
                tileWidth--;
            }
            int x = labelWidth, tileY = top + (height - raise - tileHeight - depth) / 2 + raise;
            for (int tile : player.hand()) {
                TileGui.tileArtwork(graphics, tile, x, tileY, tileWidth, false, false, false, false, depth,
                    preset, appearance, artwork, dimensions);
                x += tileWidth;
            }
            for (var meld : player.melds()) {
                x += separation(tileWidth);
                var layout = player.layout(meld, seat);
                TileGui.meldArtwork(graphics, layout, x, tileY, tileWidth, depth, preset, appearance, artwork);
                x += TileGui.meldWidth(layout, tileWidth);
            }
            if (waits.isEmpty()) continue;
            x += 10;
            MahjongUi.groove(graphics, x, tileY - pad, waits.size() * tileWidth + 2 * pad, tileHeight + depth + 2 * pad);
            x += pad;
            for (int tile : waits) {
                TileGui.tileArtwork(graphics, tile, x, tileY, tileWidth, false, false, false, false, depth,
                    preset, appearance, artwork, dimensions);
                x += tileWidth;
            }
        }
    }

    /** The generic no-winner page used by other draws. */
    private void drawHands(GuiGraphicsExtractor graphics, int x, int y, int span, int available) {
        int columns = 2, rows = (view.seats().size() + 1) / 2;
        int cardWidth = span / columns, cardHeight = available / rows;
        for (int seat = 0; seat < view.seats().size(); seat++) {
            var player = view.seats().get(seat);
            int cx = x + seat % columns * cardWidth, cy = y + seat / columns * cardHeight;
            boolean own = seat == view.viewerSeat();
            if (own) MahjongUi.ownGroove(graphics, cx, cy, cardWidth - 6, cardHeight - 6);
            else MahjongUi.groove(graphics, cx, cy, cardWidth - 6, cardHeight - 6);
            name(graphics, seat, view.name(seat), cx + 8, cy + 6, cardWidth - 24, TEXT);
            graphics.text(font, player.status(), cx + 8, cy + 18, player.exposed() ? MahjongUi.POSITIVE : MUTED, true);
            int concealed = player.exposed() ? player.hand().size() : 0;
            if (concealed > 0 || !player.melds().isEmpty()) {
                int tileWidth = Math.max(4, Math.min(16, (cardHeight - 40) * 2 / 3));
                while (tileWidth > 4 && handWidth(concealed, player, seat, tileWidth, false) > cardWidth - 22) tileWidth--;
                int tx = cx + 8, tileY = cy + 32;
                if (player.exposed()) for (int tile : player.hand()) {
                    TileGui.tileArtwork(graphics, tile, tx, tileY, tileWidth, false, false, false, false, 0, preset, appearance, artwork, TileDimensions.LARGE);
                    tx += tileWidth;
                }
                for (var meld : player.melds()) {
                    tx += separation(tileWidth);
                    TileGui.meldArtwork(graphics, player.layout(meld, seat), tx, tileY, tileWidth, 0, preset, appearance, artwork);
                    tx += TileGui.meldWidth(player.layout(meld, seat), tileWidth);
                }
            }
        }
    }

    /**
     * Final standings, one plaque per player in order of rank, first place taller and the viewer's plaque red. The rank,
     * portrait and name stand at the left; the points are large at the right, with Riichi's final result beside them
     * in the gain or loss color.
     */
    private void standings(GuiGraphicsExtractor graphics, int x, int y, int span, int available) {
        var order = IntStream.range(0, view.seats().size()).boxed().toList();
        boolean ranked = view.finalRanks().size() == view.seats().size();
        if (ranked) order = order.stream().sorted(Comparator.comparingInt(seat -> view.finalRanks().get(seat))).toList();
        int count = order.size(), gap = 4;
        int base = Math.clamp((int) ((available - gap * (count - 1)) / (count + 0.25f)), 20, 56);
        int rowY = y;
        MahjongUi.scissor(graphics, x - 1, y - 1, x + span + 1, y + available + 1);
        for (int index = 0; index < count; index++) {
            int seat = order.get(index);
            var player = view.seats().get(seat);
            int rank = ranked ? view.finalRanks().get(seat) : index + 1;
            int height = index == 0 ? base + base / 4 : base;
            long enterAt = UiMotion.stagger(started, index, UiMotion.STAGGER);
            float enter = UiMotion.progress(enterAt, UiMotion.SLIDE), alpha = UiMotion.alpha(enter);
            int by = rowY;
            rowY += height + gap;
            if (alpha <= 0.03f) continue;
            int bx = x;
            float offset = UiMotion.slideOffset(enter, 48);
            graphics.pose().pushMatrix();
            graphics.pose().translate(offset, 0);
            MahjongUi.plaque(graphics, bx, by, span - 2, height - 2, seat == view.viewerSeat(), alpha);
            int scale = height >= 44 ? 4 : height >= 30 ? 3 : 2;
            MahjongUi.big(graphics, font, Component.literal(Integer.toString(rank)), bx + 20, by + (height - 8 * scale) / 2,
                MahjongUi.fade(MahjongUi.rankColor(rank), alpha), scale, 0);
            int face = Math.clamp(height - 14, 10, 36), faceX = bx + 42;
            if (player.occupied()) {
                PlayerPortrait.draw(graphics, participantId.apply(seat), player.entityBot(), player.bot(), player.name().getString(), faceX, by + (height - face) / 2, face, alpha);
            }
            float tally = UiMotion.easeOut(UiMotion.progress(enterAt + UiMotion.SLIDE, 600));
            int right = bx + span - 12;
            if (seat < view.finalScores().size()) {
                double result = view.finalScores().get(seat);
                Component resultText = Component.literal(String.format(Locale.ROOT, "%+.1f", result * tally));
                Component widest = Component.literal(String.format(Locale.ROOT, "%+.1f", result));
                MahjongUi.big(graphics, font, resultText, right, by + (height - 16) / 2,
                    MahjongUi.fade(result > 0 ? MahjongUi.POSITIVE : result < 0 ? MahjongUi.NEGATIVE : MUTED, alpha), 2, 1);
                right -= MahjongUi.big(null, font, widest, 0, 0, TEXT, 2, 1) + 16;
            }
            Component points = Component.literal(Long.toString(Math.round(player.points() * (double) tally)));
            int pointsWidth = MahjongUi.big(null, font, Component.literal(Long.toString(player.points())), 0, 0, TEXT, scale, 1);
            MahjongUi.big(graphics, font, points, right, by + (height - 8 * scale) / 2, MahjongUi.fade(TEXT, alpha), scale, 1);
            int nameX = faceX + face + 10;
            line(graphics, view.name(seat), nameX, by + (height - 8) / 2, right - pointsWidth - 10 - nameX, MahjongUi.fade(TEXT, alpha));
            graphics.pose().popMatrix();
            int hitX = bx + Math.round(offset);
            hits.add(new Hit(hitX, by, Math.max(0, x + span - hitX), height, view.name(seat).copy().append("  ").append(TableResultState.points(player.variant(), player.points()))));
        }
        graphics.disableScissor();
    }

    /**
     * Each seat's plaque at its side of the table as the viewer sees it, with a curved arrow from every payer to its
     * receiver. The plaques enter one after another, the arrows sweep in after them, and then the points count.
     */
    private void pointChanges(GuiGraphicsExtractor graphics, int top, int width, int height) {
        int count = view.seats().size();
        // The plaques grow with the body but always leave room between the rows for the arrows.
        int cardHeight = Math.clamp((height - 44) / 3, 46, 64);
        int cardWidth = Math.min(Math.clamp(width * 34 / 100, 150, 200), width * 2 / 5 - 8);
        if (height < 3 * cardHeight + 8) {
            // Once the three rows meet, keep the side plaques in separate columns.
            cardHeight = Math.clamp(height / 3, 34, cardHeight);
            cardWidth = Math.min(cardWidth, (width - 16) / 3);
        }
        int middleX = width / 2, middleY = top + height / 2;
        var boxes = new ScreenRectangle[] {
            new ScreenRectangle(middleX - cardWidth / 2, top + height - cardHeight, cardWidth, cardHeight),
            new ScreenRectangle(width - cardWidth, middleY - cardHeight / 2, cardWidth, cardHeight),
            new ScreenRectangle(middleX - cardWidth / 2, top, cardWidth, cardHeight),
            new ScreenRectangle(0, middleY - cardHeight / 2, cardWidth, cardHeight)
        };
        long[][] amounts = new long[4][4];
        for (var transfer : view.transfers()) {
            int from = TableBoard.side(transfer.payer(), view.viewerSeat(), count);
            int to = TableBoard.side(transfer.receiver(), view.viewerSeat(), count);
            amounts[from][to] += transfer.points();
        }
        var arrows = new ArrayList<PaymentArrow>();
        for (int from = 0; from < 4; from++) for (int to = 0; to < 4; to++) {
            if (amounts[from][to] > 0) arrows.add(paymentArrow(boxes, from, to, middleX, middleY, amounts[to][from] > 0));
        }
        long arrowsAt = UiMotion.stagger(started, count - 1, UiMotion.STAGGER) + UiMotion.SLIDE;
        long countAt = arrows.isEmpty() ? arrowsAt : UiMotion.stagger(arrowsAt, arrows.size() - 1, UiMotion.STAGGER) + UiMotion.SLIDE;
        float tally = UiMotion.easeOut(UiMotion.progress(countAt, 750));
        MahjongUi.scissor(graphics, 0, top, width, top + height);
        for (int seat = 0; seat < count; seat++) {
            int side = TableBoard.side(seat, view.viewerSeat(), count);
            float enter = UiMotion.progress(UiMotion.stagger(started, seat, UiMotion.STAGGER), UiMotion.SLIDE);
            pointBox(graphics, boxes[side], seat, side, enter, tally);
        }
        for (int i = 0; i < arrows.size(); i++) {
            float sweep = UiMotion.easeOut(UiMotion.progress(UiMotion.stagger(arrowsAt, i, UiMotion.STAGGER), UiMotion.SLIDE));
            if (sweep > 0.02f) drawArrow(graphics, arrows.get(i), sweep);
        }
        graphics.disableScissor();
    }

    /**
     * A player's plaque: the portrait filling its height, the name and seat wind along the top, the rank large at the
     * left and the points large at the right under their change. The rank turns to the new one when the count ends.
     */
    private void pointBox(GuiGraphicsExtractor graphics, ScreenRectangle box,
                          int seat, int side, float enter, float tally) {
        float alpha = UiMotion.alpha(enter);
        if (alpha <= 0.03f) return;
        int x = box.left(), y = box.top(), height = box.height(), pad = Math.min(6, (height - 28) / 2);
        int right = box.right() - pad, bottom = y + height - pad;
        float offset = UiMotion.slideOffset(enter, 8);
        graphics.pose().pushMatrix();
        graphics.pose().translate(side == 1 ? offset : side == 3 ? -offset : 0,
            side == 0 ? offset : side == 2 ? -offset : 0);
        MahjongUi.plaque(graphics, x, y, box.width(), height, seat == view.viewerSeat(), alpha);
        var player = view.seats().get(seat);
        int textX = x + pad + (player.occupied() && box.width() - height >= 64
            ? PlayerPortrait.draw(graphics, participantId.apply(seat), player.entityBot(), player.bot(),
            player.name().getString(), x + pad, y + pad, height - 2 * pad, alpha) : 0);

        Component wind = ChineseTableControls.seatWind(seat, view.dealer(), null);
        int windWidth = font.width(wind);
        line(graphics, player.name(), textX, y + pad, right - textX - windWidth - 4, MahjongUi.fade(TEXT, alpha));
        MahjongUi.big(graphics, font, wind, right, y + pad, MahjongUi.fade(MUTED, alpha), 1, 1);

        int rank = tally < 1 ? view.rank(seat, true) : view.rank(seat, false);
        int rankScale = height - 2 * pad - 10 >= 24 ? 3 : 2;
        int rankWidth = MahjongUi.big(graphics, font, Component.literal(Integer.toString(rank)), textX, bottom - 8 * rankScale + 1,
            MahjongUi.fade(MahjongUi.rankColor(rank), alpha), rankScale, -1);

        long delta = view.delta(seat), before = view.points(seat, true);
        int scoreWidth = Math.max(font.width(Long.toString(before)), font.width(Long.toString(player.points())));
        int span = right - textX - rankWidth - 8, room = bottom - (y + pad + 10) - 10;
        int scale = 3;
        while (scale > 1 && (8 * scale > room || scoreWidth * scale > span)) scale--;
        int pointsY = bottom - 8 * scale + 1;
        Component points = Component.literal(Long.toString(before + Math.round(delta * (double) tally)));
        MahjongUi.big(graphics, font, points, right, pointsY, MahjongUi.fade(TEXT, alpha), scale, 1);
        Component change = Component.literal(delta > 0 ? "+" + delta : Long.toString(delta));
        MahjongUi.big(graphics, font, change, right, pointsY - 10, MahjongUi.fade(
            delta < 0 ? MahjongUi.NEGATIVE : delta > 0 ? MahjongUi.POSITIVE : MUTED, alpha), 1, 1);
        graphics.pose().popMatrix();
    }

    private record Point(int x, int y) {}
    /** A payment path from {@code start} to {@code tip}, curving toward {@code control}, or straight without one. */
    private record PaymentArrow(Point start, Point control, Point tip) {}

    /** {@code returned} is set when the receiver also pays the payer, so the two arrows take separate lanes. */
    private PaymentArrow paymentArrow(ScreenRectangle[] boxes, int from, int to, int x, int y, boolean returned) {
        if ((from & 1) == (to & 1)) {
            if ((from & 1) == 0) {
                // Top and bottom: straight through the middle, or one lane each way beside it.
                boolean down = from == 2;
                int lane = x + (returned ? down ? -10 : 10 : 0);
                var top = new Point(lane, boxes[2].bottom() + 3);
                var bottom = new Point(lane, boxes[0].top() - 3);
                return new PaymentArrow(down ? top : bottom, null, down ? bottom : top);
            }
            boolean right = from == 3;
            int lane = y + (returned ? right ? -8 : 8 : 0);
            var west = new Point(boxes[3].right() + 3, lane);
            var east = new Point(boxes[1].left() - 3, lane);
            return new PaymentArrow(right ? west : east, null, right ? east : west);
        }
        // Adjacent seats sweep through the empty corner between their plaques: out of the side plaque's top or bottom
        // and into the other plaque's side, or the reverse, with a lane for each direction.
        boolean fromSide = (from & 1) == 1;
        int side = fromSide ? from : to, end = fromSide ? to : from;
        var sideBox = boxes[side];
        var endBox = boxes[end];
        boolean left = side == 3, top = end == 2;
        int laneX = left ? sideBox.left() + sideBox.width() * (fromSide ? 1 : 2) / 3
            : sideBox.right() - sideBox.width() * (fromSide ? 1 : 2) / 3;
        int inset = endBox.height() * (fromSide ? 30 : 70) / 100;
        int laneY = top ? endBox.top() + inset : endBox.bottom() - inset;
        int endX = left ? endBox.left() - 3 : endBox.right() + 3;
        var sidePoint = new Point(laneX, top ? sideBox.top() - 3 : sideBox.bottom() + 3);
        var endPoint = new Point(endX, laneY);
        return new PaymentArrow(fromSide ? sidePoint : endPoint, new Point(laneX, laneY), fromSide ? endPoint : sidePoint);
    }

    /**
     * An ivory stroke that widens from a faint tail toward a solid head, with a drop shadow, drawn to {@code sweep} of
     * its length so it sweeps in from the payer. Pixels are collected first so each is drawn once, which keeps the
     * fading tail and the shadow even, then drawn as horizontal runs of equal shade.
     */
    private static void drawArrow(GuiGraphicsExtractor graphics, PaymentArrow arrow, float sweep) {
        var a = arrow.start(); var b = arrow.tip();
        var c = arrow.control() == null ? new Point((a.x() + b.x()) / 2, (a.y() + b.y()) / 2) : arrow.control();
        int steps = 4 * (Math.abs(b.x() - a.x()) + Math.abs(b.y() - a.y()) + 8);
        double[] xs = new double[steps + 1], ys = new double[steps + 1], length = new double[steps + 1];
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps, u = 1 - t;
            xs[i] = u * u * a.x() + 2 * u * t * c.x() + t * t * b.x();
            ys[i] = u * u * a.y() + 2 * u * t * c.y() + t * t * b.y();
            if (i > 0) length[i] = length[i - 1] + Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
        }
        double total = length[steps], reach = total * sweep, head = 9, half = 6.5;
        // Each pixel keeps the brightest of four shades, from the faint tail to the solid head.
        var pixels = new java.util.HashMap<Long, Integer>();
        int front = 0;
        for (int i = 0; i <= steps && length[i] <= reach; i++) {
            front = i;
            if (length[i] > reach - head) continue;
            double along = length[i] / total;
            int stroke = along < .2 ? 1 : along < .45 ? 2 : along < .7 ? 3 : 4, shade = Math.min(3, (int) (along * 4));
            int left = (int) Math.floor(xs[i] - (stroke - 1) / 2.0), top = (int) Math.floor(ys[i] - (stroke - 1) / 2.0);
            for (int dx = 0; dx < stroke; dx++) for (int dy = 0; dy < stroke; dy++)
                pixels.merge(pixel(left + dx, top + dy), shade, Math::max);
        }
        // The head points along the path where the sweep has reached.
        int back = Math.max(0, front - 4);
        double dirX = xs[front] - xs[back], dirY = ys[front] - ys[back], norm = Math.hypot(dirX, dirY);
        if (norm > 0) {
            dirX /= norm; dirY /= norm;
            double tipX = xs[front] + .5, tipY = ys[front] + .5, baseX = tipX - dirX * head, baseY = tipY - dirY * head;
            double[] px = {tipX, baseX - dirY * half, baseX + dirY * half}, py = {tipY, baseY + dirX * half, baseY - dirX * half};
            int minX = (int) Math.floor(Math.min(px[0], Math.min(px[1], px[2]))), maxX = (int) Math.ceil(Math.max(px[0], Math.max(px[1], px[2])));
            int minY = (int) Math.floor(Math.min(py[0], Math.min(py[1], py[2]))), maxY = (int) Math.ceil(Math.max(py[0], Math.max(py[1], py[2])));
            for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++)
                if (inside(x + .5, y + .5, px, py)) pixels.put(pixel(x, y), 3);
        }
        var shadow = new java.util.HashMap<Long, Integer>();
        for (long key : pixels.keySet()) {
            long below = pixel((int) (key >> 32) + 1, (int) key + 1);
            if (!pixels.containsKey(below)) shadow.put(below, 0);
        }
        runs(graphics, shadow, shade -> 0x8c000000);
        runs(graphics, pixels, shade -> MahjongUi.fade(TEXT, .4f + .2f * shade));
    }

    /** Fills each row's runs of consecutive pixels that share a shade with that shade's color. */
    private static void runs(GuiGraphicsExtractor graphics, java.util.Map<Long, Integer> pixels, java.util.function.IntUnaryOperator color) {
        var keys = pixels.keySet().stream().sorted(Comparator.comparingInt((Long key) -> (int) (long) key)
            .thenComparingInt(key -> (int) (key >> 32))).toList();
        for (int i = 0; i < keys.size(); ) {
            long first = keys.get(i);
            int x = (int) (first >> 32), y = (int) first, shade = pixels.get(first), end = x + 1;
            int j = i + 1;
            while (j < keys.size() && (int) (long) keys.get(j) == y && (int) (keys.get(j) >> 32) == end
                && pixels.get(keys.get(j)) == shade) { end++; j++; }
            graphics.fill(x, y, end, y + 1, color.applyAsInt(shade));
            i = j;
        }
    }

    private static long pixel(int x, int y) { return (long) x << 32 | y & 0xffffffffL; }

    private static boolean inside(double x, double y, double[] px, double[] py) {
        double d0 = (px[1] - px[0]) * (y - py[0]) - (py[1] - py[0]) * (x - px[0]);
        double d1 = (px[2] - px[1]) * (y - py[1]) - (py[2] - py[1]) * (x - px[1]);
        double d2 = (px[0] - px[2]) * (y - py[2]) - (py[0] - py[2]) * (x - px[2]);
        return (d0 >= 0 && d1 >= 0 && d2 >= 0) || (d0 <= 0 && d1 <= 0 && d2 <= 0);
    }

    private void name(GuiGraphicsExtractor graphics, int seat, Component name, int x, int y, int span, int color) {
        name(graphics, seat, name, x, y, span, color, 1);
    }

    private void name(GuiGraphicsExtractor graphics, int seat, Component name, int x, int y, int span, int color, float alpha) {
        var p = view.seats().get(seat);
        int inset = p.occupied() ? PlayerPortrait.draw(graphics, participantId.apply(seat), p.entityBot(), p.bot(), p.name().getString(), x, y - 1, 10, alpha) : 0;
        line(graphics, name, x + inset, y, span - inset, color);
    }

    private void text(GuiGraphicsExtractor graphics, Component text, int x, int y, int span, int color) {
        if (graphics != null) MahjongUi.text(graphics, font, text, x, y, span, color, false, true);
    }

    /** A translated line whose arguments, such as the discarder's name, are set apart in brass. */
    private static Component accentArguments(Component text) {
        if (!(text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated)
            || translated.getArgs().length == 0) return text;
        Object[] args = java.util.Arrays.stream(translated.getArgs()).map(argument -> (Object) (argument instanceof Component component
            ? component.copy() : Component.literal(String.valueOf(argument))).withColor(GOLD)).toArray();
        return Component.translatable(translated.getKey(), args).withStyle(text.getStyle());
    }

    /**
     * The settlement total in large numerals with its localized unit at half their size, measured when
     * {@code graphics} is null. The number is located inside the counted text so the unit keeps each language's word
     * order.
     */
    private int points(GuiGraphicsExtractor graphics, long gain, int x, int y, int scale) {
        String full = TableResultState.points(view.seats().getFirst().variant(), gain).getString(), number = Long.toString(gain);
        int at = full.indexOf(number);
        String prefix = at < 0 ? "" : full.substring(0, at), suffix = at < 0 ? "" : full.substring(at + number.length());
        if (at < 0) number = full;
        int unitScale = Math.max(1, scale / 2), unitY = y + 8 * (scale - unitScale);
        int cursor = x;
        if (!prefix.isBlank()) cursor += MahjongUi.big(graphics, font, Component.literal(prefix.strip()), cursor, unitY, GOLD, unitScale, -1) + 3;
        cursor += MahjongUi.big(graphics, font, Component.literal(number), cursor, y, GOLD, scale, -1);
        if (!suffix.isBlank()) cursor += 3 + MahjongUi.big(graphics, font, Component.literal(suffix.strip()), cursor + 3, unitY, GOLD, unitScale, -1);
        return cursor - x;
    }

    private void line(GuiGraphicsExtractor graphics, Component text, int x, int y, int span, int color) {
        if (graphics != null) MahjongUi.text(graphics, font, text, x, y, span, color, false, true);
        if (font.width(text) > span) hits.add(new Hit(x, y, span, 10, text));
    }
    private Component winnerSummary(TableResultState.Win win) {
        var summary = view.name(win.seat()).copy();
        long gain = win.points() == null ? view.delta(win.seat()) : win.points();
        summary.append("  ").append(TableResultState.points(view.seats().getFirst().variant(), gain));
        if (!win.grade().getString().isEmpty()) summary.append("  ").append(win.grade());
        for (var row : receipts.get(view.wins().indexOf(win))) {
            summary.append("  ").append(row.label());
            if (!row.badge().getString().isEmpty()) summary.append(" ").append(row.badge());
        }
        return summary;
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double x = event.x(), y = event.y(); int button = event.button();
        if (!isMouseOver(x, y)) return false;
        double localX = (x - getX()) / (double) contentScale, localY = (y - getY()) / (double) contentScale;
        if (button == 0) for (int i = 0; i < awardHits.size(); i++) if (awardHits.get(i).contains(localX, localY)) {
            helpRow = i; RuleHelp.openAward(Minecraft.getInstance().gui.screen(), awardHits.get(i).text()); return true;
        }
        int contentWidth = (int) (width / contentScale);
        if (button == 0 && page == Page.HAND && view.wins().size() > 1 && localY >= 0 && localY < 22) {
            int tabWidth = Math.min(110, contentWidth / view.wins().size());
            if (localX >= 0 && localX < tabWidth * view.wins().size()) {
                RiichiAudio.finishResult(readout);
                winner = Math.min(view.wins().size() - 1, (int) localX / tabWidth);
                helpRow = 0;
                return true;
            }
        }
        return super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y, event.buttonInfo()), doubleClick);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (page != Page.PAYMENTS || !isMouseOver(x, y)) return false;
        paymentPage = Math.max(0, paymentPage + (vertical < 0 ? 1 : -1));
        return true;
    }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) {
        var summary = getMessage().copy();
        if (page == Page.STAKES && view.washizu() != null) {
            var washizu = view.washizu();
            summary.append(". ").append(RiichiHud.washizuSeries(washizu))
                .append(". ").append(RiichiHud.washizuStake(washizu, RiichiView.Washizu.Team.CHALLENGER))
                .append(". ").append(RiichiHud.washizuStake(washizu, RiichiView.Washizu.Team.DEFENDER));
            for (var charge : washizu.charges()) summary.append(". ").append(washizuCharge(charge)).append(" -" + charge.amount());
            if (washizu.outcome() != RiichiView.Washizu.Outcome.NONE) summary.append(". ").append(washizuOutcome(washizu));
            output.add(NarratedElementType.TITLE, summary);
            return;
        }
        for (int seat = 0; seat < view.seats().size(); seat++)
            summary.append(". ").append(view.name(seat)).append(" ")
                .append(TableResultState.points(view.seats().get(seat).variant(), view.seats().get(seat).points()));
        for (var win : view.wins()) summary.append(". ").append(winnerSummary(win));
        output.add(NarratedElementType.TITLE, summary);
        if (!awardHits.isEmpty()) output.add(NarratedElementType.USAGE, Component.translatable("ui.mchjong.result_explanation"));
        if (!awardHits.isEmpty()) output.add(NarratedElementType.HINT, RuleHelp.hover(awardHits.get(Math.clamp(helpRow, 0, awardHits.size() - 1)).text()));
    }
}
