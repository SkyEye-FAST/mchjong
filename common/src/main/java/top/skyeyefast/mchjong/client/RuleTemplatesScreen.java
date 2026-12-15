package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;

/** Client-local rule template manager shared by the editable variant rule screens. */
final class RuleTemplatesScreen<T> extends Screen implements TableChildScreen {
    private static final int ROW_HEIGHT = 20, ROW_STEP = 24, NOTICE_HEIGHT = 12;
    private final KeyedFocus focus = new KeyedFocus();
    private final Screen parent;
    private final MahjongVariant variant;
    private final Class<T> type;
    private final Supplier<T> current;
    private final Consumer<T> apply;
    private final Function<T, Component> reason;
    private SettingsLayout layout;
    private MahjongEditBox nameBox;
    private MahjongButton saveButton;
    private int page, pages;
    private List<String> names = List.of();
    private List<Row> rows = List.of();
    private Component notice;

    private record Row(String name, int y) {}

    RuleTemplatesScreen(Screen parent, MahjongVariant variant, Class<T> type,
                        Supplier<T> current, Consumer<T> apply, Function<T, Component> reason) {
        super(Component.translatable("rules.mchjong.templates.title"));
        this.parent = parent;
        this.variant = variant;
        this.type = type;
        this.current = current;
        this.apply = apply;
        this.reason = reason;
    }

    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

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
        return key.equals("save") ? "name" : "back";
    }

    private <W extends AbstractWidget> W addKeyedWidget(String key, W widget) {
        return addRenderableWidget(focus.track(key, widget));
    }

    @Override protected void init() {
        String typed = nameBox == null ? "" : nameBox.getValue();
        focus.clear();
        names = RuleTemplates.list(variant);
        int desired = Math.min(8, Math.max(4, names.size() + 1)) * ROW_STEP + 16;
        layout = SettingsLayout.of(width, height, 0, desired);
        int left = layout.left(), span = layout.span(), top = layout.contentTop();

        int saveWidth = Math.min(76, Math.max(54, span / 4));
        nameBox = new MahjongEditBox(font, left, top, span - saveWidth - 4, 20,
            Component.translatable("rules.mchjong.templates.name"));
        nameBox.setMaxLength(RuleTemplates.MAX_NAME_LENGTH);
        nameBox.setValue(typed);
        nameBox.setResponder(ignored -> updateSaveState());
        addKeyedWidget("name", nameBox);

        saveButton = addKeyedWidget("save", MahjongButton.create(Component.translatable("rules.mchjong.templates.save"), ignored -> {
            String normalized = RuleTemplates.normalizeName(nameBox.getValue());
            if (RuleTemplates.save(variant, normalized, current.get())) {
                nameBox.setValue("");
                notice = Component.translatable("rules.mchjong.templates.saved", normalized);
                rebuildWidgets();
            } else {
                notice = Component.translatable("rules.mchjong.templates.limit", RuleTemplates.MAX_TEMPLATES);
            }
        }).bounds(left + span - saveWidth, top, saveWidth, 20).build().primary());
        updateSaveState();

        int listTop = top + 28;
        int visibleRows = MahjongUi.fittingRows(layout.footer() - NOTICE_HEIGHT - listTop, ROW_HEIGHT, ROW_STEP);
        if (names.size() > visibleRows)
            visibleRows = MahjongUi.fittingRows(layout.paging() - NOTICE_HEIGHT - listTop, ROW_HEIGHT, ROW_STEP);
        pages = Math.max(1, (names.size() + visibleRows - 1) / visibleRows);
        page = Math.clamp(page, 0, pages - 1);

        int actionWidth = Math.min(58, Math.max(44, (span - 90) / 2));
        var visible = new java.util.ArrayList<Row>();
        for (int offset = 0; offset < visibleRows && page * visibleRows + offset < names.size(); offset++) {
            String name = names.get(page * visibleRows + offset);
            int rowY = listTop + offset * ROW_STEP;
            visible.add(new Row(name, rowY));

            T candidate = RuleTemplates.load(variant, name, type);
            Component loadReason = candidate == null
                ? Component.translatable("rules.mchjong.templates.invalid")
                : reason.apply(candidate);
            var loadButton = addKeyedWidget("load:" + name, MahjongButton.create(Component.translatable("rules.mchjong.templates.load"), ignored -> {
                T fresh = RuleTemplates.load(variant, name, type);
                if (fresh == null || reason.apply(fresh) != null) {
                    notice = Component.translatable("rules.mchjong.templates.invalid");
                    rebuildWidgets();
                    return;
                }
                apply.accept(fresh);
                onClose();
            }).bounds(left + span - actionWidth * 2 - 4, rowY, actionWidth, ROW_HEIGHT).build());
            if (loadReason != null) {
                loadButton.active = false;
                loadButton.setTooltip(Tooltip.create(loadReason));
            }

            addKeyedWidget("delete:" + name, MahjongButton.create(Component.translatable("rules.mchjong.templates.delete"), ignored -> {
                RuleTemplates.delete(variant, name);
                notice = null;
                rebuildWidgets();
            }).bounds(left + span - actionWidth, rowY, actionWidth, ROW_HEIGHT).build());
        }
        rows = List.copyOf(visible);

        if (pages > 1) {
            var previous = addKeyedWidget("previous", MahjongButton.create(Component.literal("‹"), ignored -> { page--; rebuildWidgets(); })
                .bounds(left, layout.paging(), 30, 20).tooltip(Tooltip.create(Component.translatable("rules.mchjong.previous"))).build());
            previous.active = page > 0;
            var next = addKeyedWidget("next", MahjongButton.create(Component.literal("›"), ignored -> { page++; rebuildWidgets(); })
                .bounds(left + span - 30, layout.paging(), 30, 20).tooltip(Tooltip.create(Component.translatable("rules.mchjong.next"))).build());
            next.active = page + 1 < pages;
        }

        addKeyedWidget("back", MahjongButton.create(Component.translatable("gui.back"), ignored -> onClose())
            .bounds(left, layout.footer(), span, 20).build());
    }

    private void updateSaveState() {
        if (saveButton == null || nameBox == null) return;
        String normalized = RuleTemplates.normalizeName(nameBox.getValue());
        boolean full = !names.contains(normalized) && names.size() >= RuleTemplates.MAX_TEMPLATES;
        saveButton.active = !normalized.isEmpty() && !full && current.get() != null;
        if (full) {
            saveButton.setTooltip(Tooltip.create(Component.translatable("rules.mchjong.templates.limit", RuleTemplates.MAX_TEMPLATES)));
        } else {
            saveButton.setTooltip(null);
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        layout.paint(graphics, font, title);
        int nameWidth = Math.max(40, layout.span() - Math.min(58, Math.max(44, (layout.span() - 90) / 2)) * 2 - 12);
        if (rows.isEmpty()) {
            MahjongUi.text(graphics, font, Component.translatable("rules.mchjong.templates.empty"),
                layout.left(), layout.contentTop() + 34, layout.span(), MahjongUi.MUTED, false);
        } else {
            for (var row : rows) {
                MahjongUi.text(graphics, font, Component.literal(row.name()), layout.left(), row.y() + 6, nameWidth, MahjongUi.TEXT, false);
            }
        }
        if (pages > 1) graphics.centeredText(font, (page + 1) + " / " + pages,
            layout.left() + layout.span() / 2, layout.paging() + 6, MahjongUi.MUTED);
        if (notice != null) {
            int controlsTop = pages > 1 ? layout.paging() : layout.footer();
            MahjongUi.text(graphics, font, notice, layout.left(), controlsTop - NOTICE_HEIGHT + (NOTICE_HEIGHT - font.lineHeight) / 2, layout.span(), MahjongUi.MUTED, false);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override public void onClose() {
        minecraft.setScreen(minecraft.level == null ? null : parent);
    }
}
