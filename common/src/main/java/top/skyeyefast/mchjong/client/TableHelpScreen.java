package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Compact, paginated text help using ordinary focus and return navigation. */
public class TableHelpScreen extends Screen implements TableChildScreen {
    private static final int TEXT_TOP = 18, LINE_STEP = 12, SECTION_GAP = 6, FOOTER_HEIGHT = 20;
    private final Screen parent;
    private final Supplier<List<Component>> contents;
    private final TileDiagram example;
    private final Runnable manual;
    private final KeyedFocus focus = new KeyedFocus();
    private List<Component> shown = List.of();
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private int page, pages;
    private int rows;
    private int left;
    private int top;
    private int span;
    private int panelHeight;
    private int exampleHeight;

    public TableHelpScreen(Screen parent, Component title, Supplier<List<Component>> contents) {
        this(parent, title, contents, null, null);
    }
    public TableHelpScreen(Screen parent, Component title, Supplier<List<Component>> contents, TileDiagram example, Runnable manual) {
        super(title); this.parent = parent; this.contents = contents; this.example = example; this.manual = manual;
    }
    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int x, int y, float partialTick) {}
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void tick() { if (!contents.get().equals(shown)) rebuildWidgets(); }

    @Override protected void rebuildWidgets() {
        String key = focus.beforeRebuild(this);
        super.rebuildWidgets();
        if (key != null) focus.restore(this, key, this::fallbackFocus);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (!super.mouseClicked(event, doubleClick)) return false;
        focus.afterClick(this, this::fallbackFocus);
        return true;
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
        clearWidgets();
        focus.clear();
        span = Math.min(360, width - 32); panelHeight = Math.min(224, height - 32);
        left = (width - span) / 2; top = (height - panelHeight) / 2;
        shown = List.copyOf(contents.get()); lines.clear();
        int textWidth = span - 2 * MahjongUi.INSET;
        for (var text : shown) {
            var paragraph = font.split(text, textWidth);
            if (paragraph.size() > 1 && text.getString().endsWith("。") && font.width(paragraph.getLast()) <= font.width("。"))
                paragraph = font.split(text, textWidth - 24);
            if (!paragraph.isEmpty()) {
                if (!lines.isEmpty()) lines.add(FormattedCharSequence.EMPTY);
                lines.addAll(paragraph);
            }
        }
        exampleHeight = example == null ? 0 : 58;
        int chrome = 2 * MahjongUi.INSET + TEXT_TOP + SECTION_GAP + exampleHeight + FOOTER_HEIGHT;
        int textHeight = lines.isEmpty() ? 0 : (lines.size() - 1) * LINE_STEP + font.lineHeight;
        panelHeight = Math.min(panelHeight, Math.max(100, textHeight + chrome));
        top = (height - panelHeight) / 2;
        rows = MahjongUi.fittingRows(panelHeight - chrome, font.lineHeight, LINE_STEP);
        pages = Math.max(1, (lines.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        int footer = footer();
        if (pages > 1) {
            var previous = addKeyedWidget("previous", MahjongButton.create(Component.literal("‹"), ignored -> { page--; rebuildWidgets(); })
                .bounds(left + MahjongUi.INSET, footer, 24, FOOTER_HEIGHT).build());
            previous.active = page > 0;
            var next = addKeyedWidget("next", MahjongButton.create(Component.literal("›"), ignored -> { page++; rebuildWidgets(); })
                .bounds(left + span - MahjongUi.INSET - 24, footer, 24, FOOTER_HEIGHT).build());
            next.active = page + 1 < pages;
        }
        int buttonWidth = manual == null ? 100 : Math.min(100, (span - 80) / 2);
        int buttonLeft = left + (span - buttonWidth * (manual == null ? 1 : 2) - (manual == null ? 0 : 4)) / 2;
        addKeyedWidget("back", MahjongButton.create(Component.translatable("gui.back"), ignored -> onClose())
            .bounds(buttonLeft, footer, buttonWidth, FOOTER_HEIGHT).build());
        if (manual != null) addKeyedWidget("manual", MahjongButton.create(Component.translatable("rules.mchjong.manual"), ignored -> manual.run())
            .bounds(buttonLeft + buttonWidth + 4, footer, buttonWidth, FOOTER_HEIGHT).build());
    }

    private int footer() { return top + panelHeight - MahjongUi.INSET - FOOTER_HEIGHT; }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        MahjongUi.panel(graphics, left, top, span, panelHeight);
        int textX = left + MahjongUi.INSET, textWidth = span - 2 * MahjongUi.INSET;
        MahjongUi.text(graphics, font, title, textX, top + MahjongUi.INSET, textWidth, MahjongUi.ACCENT, false);
        for (int row = 0; row < rows && page * rows + row < lines.size(); row++)
            graphics.text(font, lines.get(page * rows + row), textX,
                top + MahjongUi.INSET + TEXT_TOP + row * LINE_STEP, MahjongUi.TEXT, false);
        if (example != null) {
            int y = footer() - exampleHeight;
            MahjongUi.text(graphics, font, Component.translatable("rules.mchjong.example"), textX, y, textWidth, MahjongUi.MUTED, false);
            int tileWidth = Math.min(22, (textWidth - example.parts().size()) / example.parts().size());
            int drawnWidth = example.width(0, example.parts().size(), tileWidth);
            example.render(graphics, left + (span - drawnWidth) / 2, y + 22, tileWidth, 0, example.parts().size());
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override public void updateNarrationState(net.minecraft.client.gui.narration.NarrationElementOutput output) {
        super.updateNarrationState(output);
        for (var text : shown) output.add(net.minecraft.client.gui.narration.NarratedElementType.HINT, text);
    }
}
