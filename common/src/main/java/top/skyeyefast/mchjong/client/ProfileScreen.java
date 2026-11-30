package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.text.CountedText;

/**
 * A player's public statistics. The server sends every variant, player count and window at once, so tabs switch
 * locally. The body scrolls when the window is too short for a section.
 */
public final class ProfileScreen extends Screen {
    private record Group(MahjongVariant variant, int players) {}
    private record Cell(Component label, String value, int color) {}
    private static final int HEADER = 40;
    private final Screen parent;
    private final ProfileView view;
    private final List<Group> groups;
    private Group group;
    private PlayerStatistics.Window window = PlayerStatistics.Window.ALL;
    private int section;
    private long changed = Util.getMillis();
    private double scroll;
    private int contentHeight;
    private int left, top, span, panelHeight, bodyTop, bodyBottom;

    public ProfileScreen(Screen parent, ProfileView view) {
        super(Component.translatable("profile.mchjong.title"));
        this.parent = parent;
        this.view = view;
        var found = new LinkedHashSet<Group>();
        for (var variant : MahjongVariant.values()) for (int players = 4; players >= 3; players--) {
            int count = players;
            if (view.entries().stream().anyMatch(entry -> entry.variant() == variant && entry.players() == count)) found.add(new Group(variant, players));
        }
        groups = List.copyOf(found);
        group = groups.isEmpty() ? new Group(MahjongVariant.RIICHI, 4) : groups.getFirst();
    }

    public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    /** The panel draws its own dim backdrop; the vanilla blur would blur the panel drawn before the widgets. */
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}
    @Override public void onClose() { minecraft.setScreen(minecraft.level == null ? null : parent); }

    private PlayerStatistics statistics() {
        return view.entries().stream().filter(entry -> entry.variant() == group.variant() && entry.players() == group.players()
            && entry.window() == window).map(ProfileView.Entry::statistics).findFirst().orElse(null);
    }

    private void select(Runnable change) {
        change.run();
        changed = Util.getMillis();
        scroll = 0;
        rebuildWidgets();
    }

    @Override protected void init() {
        span = Math.min(580, width - 24);
        panelHeight = Math.min(height - 16, 360);
        left = (width - span) / 2;
        top = (height - panelHeight) / 2;
        int y = top + HEADER + 6, x = left;
        for (var candidate : groups) {
            var label = StatisticsLabels.variantName(candidate.variant(), candidate.players());
            int w = Math.min(span / Math.max(1, groups.size()) - 4, font.width(label) + 24);
            var button = MahjongButton.create(label, ignored -> select(() -> group = candidate)).bounds(x, y, w, 18).build()
                .navigation().selected(candidate.equals(group));
            addRenderableWidget(button);
            x += w + 4;
        }
        if (statistics() != null || !groups.isEmpty()) {
            var windowLabel = Component.translatable(window == PlayerStatistics.Window.ALL ? "profile.mchjong.window.all" : "profile.mchjong.window.recent");
            int w = font.width(windowLabel) + 20;
            addRenderableWidget(MahjongButton.create(windowLabel, ignored -> select(() -> window = window == PlayerStatistics.Window.ALL
                ? PlayerStatistics.Window.RECENT : PlayerStatistics.Window.ALL)).bounds(left + span - w, top + 9, w, 20).build());
            String[] sections = {"profile.mchjong.section.results", "profile.mchjong.section.play", null};
            int sectionWidth = (span - 8) / 3;
            for (int i = 0; i < sections.length; i++) {
                int index = i;
                Component label = sections[i] == null ? StatisticsLabels.term("patterns", group.variant()) : Component.translatable(sections[i]);
                addRenderableWidget(MahjongButton.create(label, ignored -> select(() -> section = index))
                    .bounds(left + i * (sectionWidth + 4), y + 22, sectionWidth, 18).build().navigation().selected(section == index));
            }
        }
        bodyTop = y + 46;
        bodyBottom = top + panelHeight - 30;
        int footerY = top + panelHeight - 24;
        int boardWidth = Math.min(160, span / 2 - 4);
        addRenderableWidget(MahjongButton.create(Component.translatable("leaderboard.mchjong.title"),
                ignored -> ClientStatistics.leaderboard(group.variant(), group.players()))
            .bounds(left, footerY, boardWidth, 20).build());
        addRenderableWidget(MahjongButton.create(Component.translatable("gui.back"), ignored -> onClose())
            .bounds(left + span - 100, footerY, 100, 20).build());
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (y >= bodyTop && y < bodyBottom) {
            scroll = Math.clamp(scroll - vertical * 18, 0, Math.max(0, contentHeight - (bodyBottom - bodyTop)));
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.panel(g, left - 6, top, span + 12, panelHeight);
        header(g);
        var statistics = statistics();
        g.enableScissor(left - 4, bodyTop, left + span + 4, bodyBottom);
        g.pose().pushMatrix();
        g.pose().translate(0, -Math.round(scroll));
        int y = bodyTop + 2;
        if (statistics == null || statistics.matches() == 0) {
            MahjongUi.text(g, font, Component.translatable("profile.mchjong.no_data"), left, y + 8, span, MahjongUi.MUTED, true);
            contentHeight = 24;
        } else contentHeight = switch (section) {
            case 0 -> results(g, statistics, left, y, span) - y;
            case 1 -> play(g, statistics, left, y, span) - y;
            default -> patterns(g, statistics, left, y, span) - y;
        };
        g.pose().popMatrix();
        g.disableScissor();
        if (contentHeight > bodyBottom - bodyTop) {
            int track = bodyBottom - bodyTop, thumb = Math.max(12, track * track / contentHeight);
            int thumbY = bodyTop + (int) Math.round((track - thumb) * scroll / Math.max(1, contentHeight - track));
            g.fill(left + span + 1, bodyTop, left + span + 3, bodyBottom, MahjongUi.INPUT);
            g.fill(left + span + 1, thumbY, left + span + 3, thumbY + thumb, MahjongUi.ACCENT);
        }
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void header(GuiGraphicsExtractor g) {
        PlayerPortrait.draw(g, false, false, view.name(), left + 1, top + 8, 26);
        int x = left + 36;
        MahjongUi.big(g, font, Component.literal(view.name()), x, top + 7, MahjongUi.TEXT, 2, -1);
        MahjongUi.text(g, font, CountedText.of("profile.mchjong.matches", 0, view.totalMatches()), x, top + 26,
            span / 2, MahjongUi.MUTED, false, true);
    }

    private float enter(int index) {
        return UiMotion.progress(UiMotion.stagger(changed, index, UiMotion.STAGGER), UiMotion.SLIDE);
    }

    /** Summary values, placement shares and the recent placement trend. Returns the bottom of the drawn content. */
    private int results(GuiGraphicsExtractor g, PlayerStatistics s, int x, int y, int width) {
        var cells = List.of(
            new Cell(Component.translatable("profile.mchjong.matches_label"), Integer.toString(s.matches()), MahjongUi.TEXT),
            new Cell(Component.translatable("profile.mchjong.average_placement"),
                s.completeMatches() == 0 ? "—" : StatisticsLabels.decimal(s.averagePlacement(), 2), MahjongUi.ACCENT),
            new Cell(Component.translatable("profile.mchjong.first_place_rate"),
                s.completeMatches() == 0 ? "—" : StatisticsLabels.percent(s.firstPlaceRate()), MahjongUi.RANK_1));
        y = cells(g, cells, x, y, width, 3, 0) + 8;
        boolean wide = width >= 380;
        int columnWidth = wide ? (width - 12) / 2 : width;
        int placementsTop = y;
        title(g, Component.translatable("profile.mchjong.placement_distribution"), x, y, columnWidth);
        int barY = y + 14, max = s.placementCounts().stream().mapToInt(Integer::intValue).max().orElse(0);
        for (int rank = 1; rank <= s.placementCounts().size(); rank++) {
            int count = s.placementCounts().get(rank - 1);
            float enter = enter(3 + rank);
            MahjongUi.big(g, font, Component.literal(Integer.toString(rank)), x + 10, barY + 4, MahjongUi.rankColor(rank), 2, 0);
            int barX = x + 30, barMax = columnWidth - 30 - 92;
            int length = max == 0 ? 0 : Math.round((barMax - 2) * count / (float) max * UiMotion.easeOutCubic(enter));
            MahjongUi.groove(g, barX, barY + 5, barMax, 14);
            if (length > 0) g.fill(barX + 1, barY + 6, barX + 1 + length, barY + 18, MahjongUi.rankColor(rank));
            double share = s.completeMatches() == 0 ? 0 : count / (double) s.completeMatches();
            MahjongUi.text(g, font, Component.literal(StatisticsLabels.percent(share) + "  (" + count + ")"),
                barX + barMax + 6, barY + 8, 86, MahjongUi.TEXT, false);
            barY += 27;
        }
        int trendX = wide ? x + columnWidth + 12 : x, trendY = wide ? placementsTop : barY + 6;
        title(g, Component.translatable("profile.mchjong.trend"), trendX, trendY, columnWidth);
        int chartHeight = Math.max(60, 27 * s.placementCounts().size() - 8);
        MahjongUi.box(g, trendX, trendY + 14, columnWidth, chartHeight + 4, MahjongUi.INPUT, MahjongUi.FRAME);
        for (int rank = 1; rank <= group.players(); rank++) {
            int rowY = trendY + 16 + 3 + (rank - 1) * (chartHeight - 6) / Math.max(1, group.players() - 1);
            g.text(font, Integer.toString(rank), trendX + 3, rowY - 4, MahjongUi.rankColor(rank), false);
        }
        StatisticsCharts.trend(g, s.placements(), group.players(), trendX + 14, trendY + 16, columnWidth - 20, chartHeight,
            UiMotion.easeOutCubic(UiMotion.progress(changed + 150, 600)));
        return Math.max(barY, trendY + 20 + chartHeight);
    }

    /** Rates, averages and the win method ring. */
    private int play(GuiGraphicsExtractor g, PlayerStatistics s, int x, int y, int width) {
        var variant = group.variant();
        var cells = new ArrayList<Cell>();
        cells.add(new Cell(StatisticsLabels.term("win_rate", variant), StatisticsLabels.percent(s.winRate()), MahjongUi.POSITIVE));
        cells.add(new Cell(StatisticsLabels.term("deal_in_rate", variant), StatisticsLabels.percent(s.dealInRate()), MahjongUi.NEGATIVE));
        if (variant == MahjongVariant.RIICHI)
            cells.add(new Cell(Component.translatable("profile.mchjong.riichi_rate"), StatisticsLabels.percent(s.riichiRate()), MahjongUi.ACCENT));
        cells.add(new Cell(Component.translatable("profile.mchjong.call_rate"), StatisticsLabels.percent(s.callRate()), MahjongUi.TEXT));
        cells.add(new Cell(StatisticsLabels.term("average_win", variant), StatisticsLabels.decimal(s.averageWinPoints(), 0), MahjongUi.POSITIVE));
        cells.add(new Cell(StatisticsLabels.term("average_deal_in", variant), StatisticsLabels.decimal(s.averageDealInPoints(), 0), MahjongUi.NEGATIVE));
        if (!Double.isNaN(s.readyAtDrawRate()))
            cells.add(new Cell(Component.translatable("profile.mchjong.ready_at_draw"), StatisticsLabels.percent(s.readyAtDrawRate()), MahjongUi.TEXT));
        boolean wide = width >= 380;
        int ringSpace = wide ? 132 : 0;
        int bottom = cells(g, cells, x, y, width - ringSpace, wide ? 3 : 2, 0);
        int ringX = wide ? x + width - ringSpace + 12 : x, ringY = wide ? y : bottom + 10;
        title(g, StatisticsLabels.term("win_method", variant), ringX, ringY, 120);
        int cx = ringX + 34, cy = ringY + 50;
        StatisticsCharts.donut(g, cx, cy, 30, 10, s.selfDrawShare(), MahjongUi.ACCENT, MahjongUi.RANK_2,
            UiMotion.easeOutCubic(UiMotion.progress(changed + 100, 500)));
        int legendX = ringX + 72;
        MahjongUi.box(g, legendX, cy - 16, 6, 6, MahjongUi.ACCENT, 0);
        MahjongUi.text(g, font, StatisticsLabels.selfDraw(variant), legendX + 9, cy - 17, 50, MahjongUi.TEXT, false);
        g.text(font, StatisticsLabels.percent(s.selfDrawShare()), legendX + 9, cy - 7, MahjongUi.MUTED, false);
        MahjongUi.box(g, legendX, cy + 6, 6, 6, MahjongUi.RANK_2, 0);
        MahjongUi.text(g, font, StatisticsLabels.discardWin(variant), legendX + 9, cy + 5, 50, MahjongUi.TEXT, false);
        g.text(font, StatisticsLabels.percent(Double.isNaN(s.selfDrawShare()) ? Double.NaN : 1 - s.selfDrawShare()),
            legendX + 9, cy + 15, MahjongUi.MUTED, false);
        return Math.max(bottom, cy + 34);
    }

    /** The most frequent scoring patterns and the best win. */
    private int patterns(GuiGraphicsExtractor g, PlayerStatistics s, int x, int y, int width) {
        var variant = group.variant();
        boolean wide = width >= 380;
        int listWidth = wide ? width * 3 / 5 : width;
        title(g, StatisticsLabels.term("patterns", variant), x, y, listWidth);
        int rowY = y + 14, max = s.topPatterns().stream().mapToInt(PlayerStatistics.PatternCount::count).max().orElse(1);
        for (int i = 0; i < s.topPatterns().size(); i++) {
            var pattern = s.topPatterns().get(i);
            float enter = enter(i);
            int bx = x + UiMotion.slide(enter, 20);
            MahjongUi.box(g, bx, rowY, listWidth, 18, MahjongUi.SURFACE, MahjongUi.FRAME);
            int share = Math.round((listWidth - 2) * pattern.count() / (float) max);
            g.fill(bx + 1, rowY + 1, bx + 1 + share, rowY + 17, MahjongUi.mix(MahjongUi.SURFACE, MahjongUi.ACCENT, 0.22f));
            String count = "×" + pattern.count();
            MahjongUi.text(g, font, StatisticsLabels.pattern(variant, pattern), bx + 8, rowY + 4, listWidth - 24 - font.width(count),
                MahjongUi.TEXT, false);
            g.text(font, count, bx + listWidth - 8 - font.width(count), rowY + 4, MahjongUi.ACCENT, false);
            rowY += 20;
        }
        if (s.topPatterns().isEmpty()) {
            MahjongUi.text(g, font, Component.translatable("profile.mchjong.no_wins"), x, rowY + 2, listWidth, MahjongUi.MUTED, false);
            rowY += 14;
        }
        int cardX = wide ? x + listWidth + 12 : x, cardY = wide ? y : rowY + 8, cardWidth = wide ? width - listWidth - 12 : width;
        title(g, StatisticsLabels.term("best_win", variant), cardX, cardY, cardWidth);
        var best = s.bestWin();
        if (best == null) return Math.max(rowY, cardY + 28);
        int cardTop = cardY + 14;
        int lines = Math.min(6, best.patterns().size());
        int cardHeight = 52 + lines * 11;
        MahjongUi.groove(g, cardX, cardTop, cardWidth, cardHeight);
        int numberWidth = MahjongUi.big(g, font, Component.literal(Long.toString(best.points())), cardX + 12, cardTop + 8, MahjongUi.ACCENT, 3, -1);
        MahjongUi.text(g, font, bestLabel(best), cardX + 12, cardTop + 40, cardWidth - 20, MahjongUi.MUTED, false);
        if (numberWidth + 30 > cardWidth) numberWidth = 0;
        for (int i = 0; i < lines; i++) {
            String id = best.patterns().get(i);
            MahjongUi.text(g, font, StatisticsLabels.pattern(variant, id, best.customPatternNames().get(id)),
                cardX + 14, cardTop + 52 + i * 11, cardWidth - 22, MahjongUi.TEXT, false);
        }
        return Math.max(rowY, cardTop + cardHeight + 4);
    }

    private Component bestLabel(top.skyeyefast.mchjong.engine.stats.MatchSummary.BestWin best) {
        return switch (group.variant()) {
            case RIICHI -> best.yakuman() > 0 ? Component.translatable("ui.mchjong.yakuman", best.yakuman())
                : Component.translatable("ui.mchjong.han_fu", best.han(), best.fu());
            case MCR -> Component.translatable("mcr.mchjong.total_fan", best.fan());
            case SICHUAN -> Component.translatable("sichuan.mchjong.fan_value", best.fan(), best.fanValue());
            case TAIWAN -> Component.translatable("taiwan.mchjong.tai", best.tai());
        };
    }

    private void title(GuiGraphicsExtractor g, Component text, int x, int y, int width) {
        MahjongUi.text(g, font, text, x, y + 2, width, MahjongUi.ACCENT, false, true);
    }

    /** A grid of labelled values on one groove; the values stand large under their labels. Returns the bottom. */
    private int cells(GuiGraphicsExtractor g, List<Cell> cells, int x, int y, int width, int columns, int firstIndex) {
        int cellWidth = (width - 12) / columns, cellHeight = 36, rows = (cells.size() + columns - 1) / columns;
        MahjongUi.groove(g, x, y, width, rows * cellHeight + 8);
        for (int i = 0; i < cells.size(); i++) {
            var cell = cells.get(i);
            float enter = enter(firstIndex + i);
            int cx = x + 8 + i % columns * cellWidth + UiMotion.slide(enter, 16), cy = y + 6 + i / columns * cellHeight;
            MahjongUi.text(g, font, cell.label(), cx, cy, cellWidth - 10, MahjongUi.MUTED, false, true);
            MahjongUi.big(g, font, Component.literal(cell.value()), cx, cy + 12, cell.color(), 2, -1);
        }
        return y + rows * cellHeight + 8;
    }
}
