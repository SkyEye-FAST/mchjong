package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.*;

/** Individual switches edit the parent's draft; Apply remains the server-authorized boundary. */
final class YakuSelectionScreen extends Screen implements TableChildScreen {
    private static final int CONTROL_GAP = 4;

    private record Entry(String id, YakuSet set) {
        Component name(MahjongVariant variant) {
            return set == null ? ClientVariantDefinitions.get(variant).pattern(id) : ClientYakuSets.text(set.find(id).name());
        }
        String key() { return (set == null ? "native:" : "custom:" + set.id() + ":") + id; }
    }
    private record Choice(Entry entry, MahjongButton button) {}

    private final Screen parent;
    private YakuSelection selected;
    private final Consumer<YakuSelection> choose;
    private final BooleanSupplier editable;
    private final boolean ancientAllowed;
    private List<YakuSet> shownSets = List.of();
    private List<Entry> shown = List.of();
    private final List<Choice> choices = new ArrayList<>();
    private final KeyedFocus focus = new KeyedFocus();
    private SettingsLayout layout;
    private int page, pages;
    private MahjongButton ancientToggle, reset, clear;

    YakuSelectionScreen(Screen parent, YakuSelection selected, Consumer<YakuSelection> choose, BooleanSupplier editable, boolean ancientAllowed) {
        super(Component.translatable("rules.mchjong.yaku_set.title"));
        this.parent = parent; this.selected = selected; this.choose = choose; this.editable = editable; this.ancientAllowed = ancientAllowed;
    }
    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int x, int y, float partial) {}

    @Override protected void rebuildWidgets() {
        String focusedKey = focus.beforeRebuild(this);
        super.rebuildWidgets();
        focus.restore(this, focusedKey, this::fallbackFocus);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (!super.mouseClicked(event, doubleClick)) return false;
        focus.afterClick(this, this::fallbackFocus);
        return true;
    }

    private String fallbackFocus(String key) {
        if (key.equals("page:prev")) return pages > 1 ? "page:next" : "back";
        if (key.equals("page:next")) return pages > 1 ? "page:prev" : "back";
        return null;
    }

    private <T extends AbstractWidget> T addKeyedWidget(String key, T widget) {
        return addRenderableWidget(focus.track(key, widget));
    }

    private List<YakuSet> catalog() {
        var result = new ArrayList<>(ClientYakuSets.available(selected.variant()));
        for (var frozen : selected.sets()) {
            result.removeIf(s -> s.id().equals(frozen.id())); result.add(frozen);
        }
        return result.stream().filter(s -> ancientAllowed || !s.id().equals(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT_ID))
            .sorted(java.util.Comparator.comparing(YakuSet::id)).toList();
    }
    @Override protected void init() {
        clearWidgets(); focus.clear(); choices.clear(); shownSets = catalog();
        var entries = new ArrayList<Entry>();
        YakuSelection.nativeIds(selected.variant()).stream().sorted().forEach(id -> entries.add(new Entry(id, null)));
        for (var set : shownSets) for (var award : set.awards()) entries.add(new Entry(award.id(), set));
        shown = List.copyOf(entries);
        var labels = shown.stream().map(entry -> entry.name(selected.variant())).toList();
        int span = SettingsLayout.of(width, height, 0, 0).span();
        var checkFlow = CheckFlow.layout(font, labels, index -> shown.get(index).set() != null, span);
        boolean ancient = ancientAllowed;
        int header = ancient ? 48 : 24;
        layout = SettingsLayout.of(width, height, 0, header + checkFlow.lines() * CheckFlow.LINE_HEIGHT + CONTROL_GAP);
        int half = (layout.span() - 4) / 2;
        reset = addKeyedWidget("reset", MahjongButton.create(Component.translatable("rules.mchjong.yaku_set.defaults"), ignored -> {
            if (editable.getAsBoolean()) update(YakuSelection.defaults(selected.variant()));
        }).bounds(layout.left(), layout.contentTop(), half, 20).build()); reset.active = editable.getAsBoolean();
        clear = addKeyedWidget("clear", MahjongButton.create(Component.translatable("rules.mchjong.yaku_set.clear"), ignored -> {
            if (editable.getAsBoolean()) update(new YakuSelection(selected.variant(), List.of(), YakuSelection.nativeIds(selected.variant()), java.util.Set.of()));
        }).bounds(layout.left() + half + 4, layout.contentTop(), half, 20).build()); clear.active = editable.getAsBoolean();
        ancientToggle = null;
        if (ancient) {
            var set = BuiltinYakuSets.MAHJONG_SOUL_ANCIENT;
            long count = set.awards().stream().filter(a -> selected.enabled(a.id())).count();
            boolean all = count == set.awards().size();
            var label = Component.translatable("settings.mchjong.toggle", Component.translatable("rules.mchjong.yaku_set.ancient"),
                Component.translatable(all ? "rules.mchjong.yes" : count > 0 ? "rules.mchjong.yaku_set.partial" : "rules.mchjong.no"));
            ancientToggle = addKeyedWidget("ancient", MahjongButton.create(label, ignored -> {
                if (editable.getAsBoolean()) {
                    boolean allSelected = set.awards().stream().allMatch(a -> selected.enabled(a.id()));
                    update(selected.withSet(set, !allSelected));
                }
            }).bounds(layout.left(), layout.contentTop() + 24, layout.span(), 20).build().selected(count > 0));
        }
        int listTop = layout.contentTop() + header;
        int rowHeight = CheckFlow.LINE_HEIGHT;
        int linesPerPage = MahjongUi.fittingRows(layout.footer() - listTop - CONTROL_GAP, rowHeight, rowHeight);
        if (checkFlow.lines() > linesPerPage)
            linesPerPage = MahjongUi.fittingRows(layout.paging() - listTop - CONTROL_GAP, rowHeight, rowHeight);
        pages = Math.max(1, (checkFlow.lines() + linesPerPage - 1) / linesPerPage);
        page = Math.clamp(page, 0, pages - 1);
        int firstLine = page * linesPerPage;
        int endLine = Math.min(checkFlow.lines(), firstLine + linesPerPage);
        for (int i = 0; i < shown.size(); i++) {
            var place = checkFlow.items().get(i);
            if (place.line() < firstLine || place.line() >= endLine) continue;
            var entry = shown.get(i);
            boolean on = selected.enabled(entry.id());
            int y = listTop + (place.line() - firstLine) * rowHeight;
            var name = labels.get(i);
            var narration = Component.translatable("settings.mchjong.toggle", name, Component.translatable(on ? "rules.mchjong.yes" : "rules.mchjong.no"));
            var source = entry.set() == null
                ? Component.translatable("rules.mchjong.yaku_set.native") : ClientYakuSets.text(entry.set().name());
            var tooltip = Tooltip.create(place.width() < MahjongButton.checkWidth(font, name)
                ? name.copy().append("\n").append(source) : source);
            var button = addKeyedWidget("yaku:" + entry.key(), MahjongButton.create(narration, ignored -> {
                if (editable.getAsBoolean() && available(entry)) {
                    boolean enabled = selected.enabled(entry.id());
                    update(entry.set() == null
                        ? selected.withNative(entry.id(), !enabled) : selected.withCustom(entry.set(), entry.id(), !enabled));
                }
            }).bounds(layout.left() + place.x(), y, place.width(), CheckFlow.LINE_HEIGHT).tooltip(tooltip).build().check(name, on));
            choices.add(new Choice(entry, button));
            if (place.help()) {
                addKeyedWidget("help:" + entry.key(), CheckFlow.helpButton(layout.left() + place.helpX(), y, name,
                    ignored -> minecraft.setScreen(new TableHelpScreen(this, name, () -> details(entry.set().find(entry.id()))))));
            }
        }
        if (pages > 1) {
            var previous = addKeyedWidget("page:prev", MahjongButton.create(Component.literal("‹"), ignored -> { page--; rebuildWidgets(); })
                .bounds(layout.left(), layout.paging(), 28, 20).build());
            previous.active = page > 0;
            var next = addKeyedWidget("page:next", MahjongButton.create(Component.literal("›"), ignored -> { page++; rebuildWidgets(); })
                .bounds(layout.left() + layout.span() - 28, layout.paging(), 28, 20).build());
            next.active = page + 1 < pages;
        }
        addKeyedWidget("back", MahjongButton.create(Component.translatable("gui.back"), ignored -> onClose())
            .bounds(layout.left(), layout.footer(), layout.span(), 20).build());
        updateChoices();
    }
    private void update(YakuSelection selection) { selected = selection; choose.accept(selection); rebuildWidgets(); }
    private boolean available(Entry entry) {
        return entry.set() == null || selected.enabled(entry.id()) || ClientYakuSets.available(selected.variant()).contains(entry.set());
    }
    private void updateChoices() {
        boolean canEdit = editable.getAsBoolean();
        reset.active = clear.active = canEdit;
        if (ancientToggle != null) ancientToggle.active = canEdit;
        for (var choice : choices) choice.button().active = canEdit && available(choice.entry());
    }
    private static List<Component> details(YakuSet.Definition award) {
        var reward = award.reward();
        return List.of(reward.type() == YakuSet.RewardType.TAI ? Component.translatable("taiwan.mchjong.tai", reward.closed())
            : Component.translatable("rules.mchjong.yaku_set." + (reward.type() == YakuSet.RewardType.HAN ? "han" : "yakuman"), reward.closed(), reward.open()),
            ClientYakuSets.text(award.description()));
    }
    @Override public void tick() { if (!shownSets.equals(catalog())) rebuildWidgets(); else updateChoices(); }
    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float partial) {
        layout.paint(graphics, font, title);
        if (pages > 1) graphics.centeredText(font, (page + 1) + " / " + pages, width / 2, layout.paging() + 6, MahjongUi.MUTED);
        super.extractRenderState(graphics, x, y, partial);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
