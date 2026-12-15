package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Preset pages retain the same authorized box menu until the player leaves it. */
abstract class MahjongBoxPresetScreen<P> extends Screen {
    private static final int CONTENT_WIDTH = 304;
    private static final int TAB_Y = 34;
    static final int ROW_HEIGHT = 20;
    private static final int ROW_GAP = 5;
    private static final int ROW_TOP = TAB_Y + ROW_HEIGHT + 8;
    private static final int ROW_STEP = ROW_HEIGHT + ROW_GAP;
    private static final int NAV_GAP = 6;

    protected final MahjongBoxScreen parent;
    private final KeyedFocus focus = new KeyedFocus();
    private boolean returning;
    private int presetRevision;
    private int page;
    private PresetSource source = PresetSource.SERVER;
    private Layout layout;
    private List<P> shown = List.of();

    MahjongBoxPresetScreen(Component title, MahjongBoxScreen parent) {
        super(title);
        this.parent = parent;
    }

    record Layout(int left, int span, int footer, int navigation, int rows, int page, int pages) {
        static Layout of(int width, int height, int entries, int requestedPage) {
            int span = Math.min(CONTENT_WIDTH, width - 2 * MahjongUi.PANEL_CONTENT_MARGIN);
            int footer = height - MahjongUi.PANEL_CONTENT_MARGIN - ROW_HEIGHT;
            int navigation = footer - ROW_HEIGHT - NAV_GAP;
            int rows = fitRows(footer);
            if (entries > rows) rows = fitRows(navigation);
            int pages = entries == 0 ? 1 : (entries - 1) / rows + 1;
            return new Layout((width - span) / 2, span, footer, navigation, rows,
                Math.clamp(requestedPage, 0, pages - 1), pages);
        }

        private static int fitRows(int bottom) {
            // Leave the last tile's shadow clear of the footer controls.
            int available = bottom - ROW_TOP - ROW_GAP;
            return MahjongUi.fittingRows(available, ROW_HEIGHT, ROW_STEP);
        }
        int rowY(int index) { return ROW_TOP + index * ROW_STEP; }
        int first() { return page * rows; }
        int end(int size) { return first() + Math.min(rows, size - first()); }
        boolean paginated() { return pages > 1; }
    }

    protected abstract List<P> choices(PresetSource source);
    protected abstract MahjongButton presetButton(P preset, int left, int top, int span);
    protected abstract void renderPreview(GuiGraphicsExtractor graphics, P preset, int left, int top);

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int x, int y, float partialTick) {}

    @Override protected final void init() {
        presetRevision = PresetSource.revision();
        focus.clear();
        var choices = choices(source);
        layout = Layout.of(width, height, choices.size(), page);
        page = layout.page();
        shown = choices.subList(layout.first(), layout.end(choices.size()));

        int left = layout.left(), span = layout.span();
        var tabs = source.tabs(left, TAB_Y, span, value -> {
            source = value;
            changePage(0);
        });
        for (int i = 0; i < tabs.size(); i++) addKeyedWidget("source:" + i, tabs.get(i));
        for (int i = 0; i < shown.size(); i++) {
            P preset = shown.get(i);
            addKeyedWidget("preset:" + preset, presetButton(preset, left, layout.rowY(i), span));
        }
        if (layout.paginated()) {
            var previous = MahjongButton.create(Component.literal("<"), ignored -> changePage(page - 1))
                .bounds(left, layout.navigation(), 30, ROW_HEIGHT).build();
            previous.active = page > 0;
            addKeyedWidget("previous", previous);
            var next = MahjongButton.create(Component.literal(">"), ignored -> changePage(page + 1))
                .bounds(left + span - 30, layout.navigation(), 30, ROW_HEIGHT).build();
            next.active = page + 1 < layout.pages();
            addKeyedWidget("next", next);
        }
        addKeyedWidget("done", MahjongButton.create(Component.translatable("gui.done"), ignored -> onClose())
            .bounds(left, layout.footer(), span, ROW_HEIGHT).build().primary());
    }

    private void changePage(int value) {
        page = value;
        rebuildWidgets();
    }

    private void addKeyedWidget(String key, MahjongButton widget) {
        addRenderableWidget(focus.track(key, widget));
    }

    @Override protected void rebuildWidgets() {
        String focusedKey = focus.beforeRebuild(this);
        super.rebuildWidgets();
        if (focusedKey != null) focus.restore(this, focusedKey, this::fallbackFocus);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (!super.mouseClicked(event, doubleClick)) return false;
        focus.afterClick(this, this::fallbackFocus);
        return true;
    }

    private String fallbackFocus(String key) {
        if (layout.paginated() && key.equals("previous")) return "next";
        if (layout.paginated() && key.equals("next")) return "previous";
        return "done";
    }

    @Override public final void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        MahjongUi.backdrop(graphics, width, height, CONTENT_WIDTH);
        if (layout != null) {
            MahjongUi.text(graphics, font, Component.translatable("item.mchjong.mahjong_box").append(" › ").append(title),
                layout.left() + 10, MahjongUi.PANEL_CONTENT_MARGIN, layout.span() - 20, MahjongUi.ACCENT, false);
            for (int i = 0; i < shown.size(); i++) renderPreview(graphics, shown.get(i), layout.left(), layout.rowY(i));
            if (layout.paginated()) graphics.centeredText(font, (page + 1) + " / " + layout.pages(),
                width / 2, layout.navigation() + (ROW_HEIGHT - font.lineHeight) / 2, MahjongUi.MUTED);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.boxMenu()
                || !minecraft.player.isAlive()) minecraft.setScreen(null);
        else if (presetRevision != PresetSource.revision()) rebuildWidgets();
    }

    @Override public void onClose() {
        returning = minecraft.player != null && minecraft.player.containerMenu == parent.boxMenu();
        minecraft.setScreen(returning ? parent : null);
    }

    @Override public void removed() {
        if (!returning) parent.removed();
    }
}
