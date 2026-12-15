package top.skyeyefast.mchjong.client;

import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.text.CountedText;

/**
 * Server-wide rankings for one variant and player count. Categories switch locally; another variant is requested
 * from the server. The viewer's own position stays visible below the list.
 */
public final class LeaderboardScreen extends Screen {
    private static final int ROW = 24, ROW_HEIGHT = 20, OWN_GAP = 6;
    private final Screen parent;
    private final LeaderboardView view;
    private final KeyedFocus focus = new KeyedFocus();
    private int board;
    private int page, pages;
    private long changed = Util.getMillis();
    private int left, top, span, panelHeight, listTop, listBottom, rows;

    public LeaderboardScreen(Screen parent, LeaderboardView view) {
        super(Component.translatable("leaderboard.mchjong.title"));
        this.parent = parent;
        this.view = view;
    }

    public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    /** The panel draws its own dim backdrop; the vanilla blur would blur the panel drawn before the widgets. */
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}
    @Override public void onClose() { minecraft.setScreen(minecraft.level == null ? null : parent); }

    private LeaderboardView.Board current() { return view.boards().isEmpty() ? null : view.boards().get(Math.clamp(board, 0, view.boards().size() - 1)); }

    private void select(Runnable change) { change.run(); changed = Util.getMillis(); rebuildWidgets(); }

    @Override protected void rebuildWidgets() {
        String key = focus.beforeRebuild(this);
        super.rebuildWidgets();
        if (key != null) focus.restore(this, key, this::fallbackFocus);
    }

    private String fallbackFocus(String key) {
        if (pages > 1 && key.equals("previous")) return "next";
        if (pages > 1 && key.equals("next")) return "previous";
        return "back";
    }

    private MahjongButton addKeyedWidget(String key, MahjongButton button) {
        return addRenderableWidget(focus.track(key, button));
    }

    @Override protected void init() {
        focus.clear();
        span = Math.min(520, width - 2 * MahjongUi.PANEL_CONTENT_MARGIN);
        panelHeight = Math.min(height - 16, 360);
        left = (width - span) / 2;
        top = (height - panelHeight) / 2;
        int y = top + MahjongUi.INSET + 22, variantWidth = (span - 4) / 2;
        var groups = StatisticsLabels.groups();
        var variant = StatisticsLabels.variantName(view.variant(), view.players());
        var variants = groups.stream().map(group -> StatisticsLabels.variantName(group.variant(), group.players())).toList();
        int selectedVariant = groups.indexOf(new StatisticsLabels.Group(view.variant(), view.players()));
        addKeyedWidget("variant", MahjongButton.create(variant, anchor ->
            MahjongDropdown.open(this, (MahjongButton) anchor, variant, variants, selectedVariant, index -> {
                var group = groups.get(index);
                ClientStatistics.leaderboard(group.variant(), group.players());
            }, index -> null)).bounds(left, y, variantWidth, 18).build().dropdown());
        var current = current();
        if (current != null) {
            var categories = view.boards().stream().map(entry -> StatisticsLabels.category(entry.category(), view.variant())).toList();
            var category = StatisticsLabels.category(current.category(), view.variant());
            addKeyedWidget("category", MahjongButton.create(category, anchor ->
                MahjongDropdown.open(this, (MahjongButton) anchor, category, categories, board,
                    index -> select(() -> { board = index; page = 0; }), index -> null))
                .bounds(left + variantWidth + 4, y, span - variantWidth - 4, 18).build().dropdown());
        }
        listTop = y + 24;
        int footerY = top + panelHeight - MahjongUi.INSET - 20;
        boolean own = current != null && current.own() != null;
        int listLimit = own ? footerY - ROW - OWN_GAP : footerY;
        rows = MahjongUi.fittingRows(listLimit - listTop, own ? ROW : ROW_HEIGHT, ROW);
        listBottom = Math.min(listTop + rows * ROW, listLimit);
        int entries = current == null ? 0 : current.entries().size();
        pages = Math.max(1, (entries + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        if (pages > 1) {
            var previous = addKeyedWidget("previous", MahjongButton.create(Component.literal("<"), ignored -> select(() -> page--))
                .bounds(left, footerY, 24, 20).tooltip(Tooltip.create(Component.translatable("ui.mchjong.previous_page"))).build());
            previous.active = page > 0;
            var next = addKeyedWidget("next", MahjongButton.create(Component.literal(">"), ignored -> select(() -> page++))
                .bounds(left + 28, footerY, 24, 20).tooltip(Tooltip.create(Component.translatable("ui.mchjong.next_page"))).build());
            next.active = page + 1 < pages;
        }
        addKeyedWidget("back", MahjongButton.create(Component.translatable("gui.back"), ignored -> onClose())
            .bounds(left + span - 100, footerY, 100, 20).build());
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            focus.afterClick(this, this::fallbackFocus);
            return true;
        }
        double x = event.x(), y = event.y(); int button = event.button();
        var current = current();
        if (button != 0 || current == null) return false;
        if (x >= left && x < left + span && y >= listTop && y < listBottom) {
            int index = page * rows + (int) ((y - listTop) / ROW);
            if (index < current.entries().size()) { ClientStatistics.profile(current.entries().get(index).name()); return true; }
        }
        int ownY = listBottom + OWN_GAP;
        if (current.own() != null && x >= left && x < left + span && y >= ownY && y < ownY + ROW) {
            ClientStatistics.profile(current.own().name());
            return true;
        }
        return false;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.panel(g, left - MahjongUi.INSET, top, span + 2 * MahjongUi.INSET, panelHeight);
        int titleY = top + MahjongUi.INSET;
        if (MahjongUi.big(null, font, title, 0, 0, MahjongUi.TEXT, 2, -1) <= span / 2 - 8)
            MahjongUi.big(g, font, title, left + 2, titleY, MahjongUi.TEXT, 2, -1);
        else MahjongUi.text(g, font, title, left + 2, titleY + 2, span / 2 - 8, MahjongUi.TEXT, false, true);
        var current = current();
        if (current != null) {
            var requirement = StatisticsLabels.requirement(current.category(), view.variant());
            MahjongUi.text(g, font, requirement, left + span / 2, titleY + 4, span / 2 - 12, MahjongUi.MUTED, false, true);
            if (current.entries().isEmpty())
                MahjongUi.text(g, font, Component.translatable("leaderboard.mchjong.empty"), left, listTop + 12, span, MahjongUi.MUTED, true);
            MahjongUi.scissor(g, left, listTop, left + span, listBottom);
            for (int row = 0; row < rows && page * rows + row < current.entries().size(); row++) {
                var entry = current.entries().get(page * rows + row);
                float enter = UiMotion.progress(UiMotion.stagger(changed, row, UiMotion.STAGGER), UiMotion.SLIDE);
                float alpha = UiMotion.alpha(enter), offset = UiMotion.slideOffset(enter, 28);
                if (alpha <= 0.03f) continue;
                int y = listTop + row * ROW;
                boolean hovered = mouseX >= left + offset && mouseX < left + span && mouseY >= y && mouseY < y + ROW;
                g.pose().pushMatrix();
                g.pose().translate(offset, 0);
                entry(g, entry, current.category(), left, y, hovered, false, alpha);
                g.pose().popMatrix();
            }
            g.disableScissor();
            if (current.own() != null) {
                int y = listBottom + OWN_GAP;
                entry(g, current.own(), current.category(), left, y, mouseY >= y && mouseY < y + ROW && mouseX >= left && mouseX < left + span, true, 1);
            }
        }
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    /**
     * One ranking row on its own groove, the viewer's red: the place, large and in its medal color for the first three,
     * the name, the qualifying matches and the value.
     */
    private void entry(GuiGraphicsExtractor g, LeaderboardView.Entry entry, LeaderboardView.Category category, int x, int y, boolean hovered, boolean own, float alpha) {
        int position = entry.position(), height = ROW_HEIGHT;
        if (own) MahjongUi.ownGroove(g, x, y, span, height, alpha);
        else MahjongUi.groove(g, x, y, span, height, alpha);
        if (hovered && !own) g.fill(x + 1, y + 1, x + span - 1, y + height - 1, MahjongUi.fade(MahjongUi.HOVER, alpha));
        var place = Component.literal(Integer.toString(position));
        if (position <= 3) MahjongUi.big(g, font, place, x + 15, y + (height - 16) / 2, MahjongUi.fade(MahjongUi.rankColor(position), alpha), 2, 0);
        else MahjongUi.big(g, font, place, x + 15, y + (height - 8) / 2, MahjongUi.fade(MahjongUi.MUTED, alpha), 1, 0);
        int face = height - 6;
        PlayerPortrait.draw(g, entry.uuid(), false, false, entry.name(), x + 32, y + 3, face, alpha);
        String value = StatisticsLabels.value(category, entry.value());
        int valueWidth = MahjongUi.big(g, font, Component.literal(value), x + span - 10, y + (height - 16) / 2,
            MahjongUi.fade(position == 1 ? MahjongUi.ACCENT : MahjongUi.TEXT, alpha), 2, 1);
        Component matches = CountedText.of("profile.mchjong.matches", 0, entry.matches());
        int matchesWidth = font.width(matches);
        MahjongUi.text(g, font, matches, x + span - 22 - valueWidth - matchesWidth, y + (height - 8) / 2, matchesWidth, MahjongUi.fade(MahjongUi.MUTED, alpha), false, true);
        int nameX = x + 40 + face;
        MahjongUi.text(g, font, Component.literal(entry.name()), nameX, y + (height - 8) / 2, x + span - 30 - valueWidth - matchesWidth - nameX,
            MahjongUi.fade(MahjongUi.TEXT, alpha), false, true);
    }
}
