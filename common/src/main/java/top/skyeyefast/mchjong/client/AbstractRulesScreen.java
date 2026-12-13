package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Shared draft, server acknowledgement, category rail and footer chrome for editable rule screens. */
abstract class AbstractRulesScreen<R> extends Screen implements TableChildScreen {
    private static final int ROW_HEIGHT = 24, FLOW_GAP = 4, NOTICE_HEIGHT = 14;

    protected record Label(Component text, Component tooltip, int x, int y, int width) {}
    protected record Binding(AbstractWidget widget, Supplier<Component> reason, Component help, Component prefix) {}

    /** Creates the square check-line help button positioned at {@code (x, y)}. */
    @FunctionalInterface
    protected interface HelpFactory {
        MahjongButton create(int x, int y);
    }

    /**
     * One compact switch packed into a category's check flow. {@code key} identifies the control for
     * {@link KeyedFocus}; {@code label} is constant across values; {@code reason} returns why editing is blocked or
     * {@code null}; {@code toggle} updates the draft without rebuilding; {@code help} is optional.
     */
    protected record CheckItem(String key, Component label, boolean enabled, Supplier<Component> reason,
                               Component description, Runnable toggle, HelpFactory help) {}

    /**
     * Content of the active category laid out as leading rows, one check flow of switches, and trailing action rows,
     * each preserving its relative order.
     */
    protected record Section(List<IntConsumer> rows, List<CheckItem> checks, List<IntConsumer> trailingRows) {
        Section(List<IntConsumer> rows) { this(rows, List.of(), List.of()); }
        Section(List<IntConsumer> rows, List<CheckItem> checks) { this(rows, checks, List.of()); }
    }

    private enum LineKind { ROW, CHECK, TRAILING }
    private record PageLine(LineKind kind, int index, int yOffset) {}

    protected final Screen parent;
    protected final BlockPos pos;
    protected TableRoomView baseline;
    protected R original;
    protected R draft;
    protected R pending;
    protected int pendingTicks;
    protected boolean rejected;
    protected int category;
    protected int page;
    protected int pages;
    protected SettingsLayout layout;
    protected MahjongButton apply;
    protected MahjongButton reload;
    protected MahjongButton cancel;
    private final List<Binding> bindings = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final KeyedFocus focus = new KeyedFocus();

    AbstractRulesScreen(Component title, Screen parent, BlockPos pos) {
        super(title);
        this.parent = parent;
        this.pos = pos.immutable();
    }

    final BlockPos tablePos() { return pos; }
    @Override public final Screen parent() { return parent; }
    @Override public final boolean isPauseScreen() { return false; }
    @Override public final void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

    abstract MahjongVariant variant();
    protected abstract R confirmedRules();
    protected abstract List<Component> categories();
    /** Builds the active category's leading rows, check items and trailing action rows. */
    protected abstract Section buildContent();
    protected abstract void sendRules(R proposed);

    protected boolean paginated() { return !categories().isEmpty(); }
    protected int contentHeight(int bodyHeight) { return bodyHeight + NOTICE_HEIGHT; }
    protected boolean invalid() { return false; }
    protected boolean canApply(TableRoomView room) { return !invalid(); }
    protected Component extraNotice(TableRoomView room) { return null; }
    protected void onReload() {}

    protected final MahjongTableBlockEntity table() {
        var level = Minecraft.getInstance().level;
        return level != null && level.getBlockEntity(pos) instanceof MahjongTableBlockEntity found ? found : null;
    }

    protected final TableRoomView room() {
        var table = table();
        return table == null ? null : table.clientRoom();
    }

    protected final void setBaseline(TableRoomView room, R rules) {
        baseline = room;
        original = rules;
        draft = rules;
        rejected = false;
    }

    protected final void loadConfirmed() {
        var room = room();
        var confirmed = confirmedRules();
        if (room == null || confirmed == null || room.variant() != variant()) return;
        if (baseline != null && !room.tableId().equals(baseline.tableId())) return;
        setBaseline(room, confirmed);
        onReload();
    }

    protected final boolean sameTable(TableRoomView room) {
        return baseline != null && room != null && room.variant() == variant()
            && room.tableId().equals(baseline.tableId()) && room.incarnation().equals(baseline.incarnation());
    }

    protected final boolean stale(TableRoomView room) {
        return !sameTable(room) || room.decision() != baseline.decision();
    }

    protected final Component baseEditReason(TableRoomView room) {
        if (Minecraft.getInstance().getConnection() == null) return Component.translatable("rules.mchjong.disconnected");
        if (pending != null) return Component.translatable("rules.mchjong.pending");
        if (stale(room)) return Component.translatable("rules.mchjong.stale");
        if (!room.lobby() || room.exitVote() != null) return Component.translatable("rules.mchjong.phase_locked");
        return RoomLobby.host(room) ? null : Component.translatable("rules.mchjong.host_only");
    }

    protected Component editReason(TableRoomView room) {
        return baseEditReason(room);
    }

    @Override protected void rebuildWidgets() {
        String focusedKey = focus.beforeRebuild(this);
        super.rebuildWidgets();
        focus.restore(this, focusedKey);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!super.mouseClicked(event, doubleClick)) return false;
        focus.afterClick(this);
        return true;
    }

    /** Registers {@code widget} under {@code key} for {@link KeyedFocus} restoration across rebuilds. */
    protected final <W extends AbstractWidget> W addKeyedWidget(String key, W widget) {
        return addRenderableWidget(focus.track(key, widget));
    }

    protected final <W extends AbstractWidget> W bind(W widget, Supplier<Component> reason, Component help) {
        return bind(widget, reason, help, null);
    }

    private <W extends AbstractWidget> W bind(W widget, Supplier<Component> reason, Component help, Component prefix) {
        bindings.add(new Binding(widget, reason, help, prefix));
        return widget;
    }

    protected final void addLabel(Component text, Component tooltip, int x, int y, int width) {
        labels.add(new Label(text, tooltip, x, y, width));
    }

    void receivedView(boolean reply) {
        var room = room();
        if (pending != null && reply) {
            var confirmed = confirmedRules();
            boolean accepted = sameTable(room) && room.decision() != baseline.decision() && pending.equals(confirmed);
            pending = null;
            if (accepted) {
                onClose();
                return;
            }
            rejected = true;
        }
        if (apply != null) updateControls();
    }

    @Override protected void init() {
        clearWidgets();
        focus.clear();
        bindings.clear();
        labels.clear();
        if (draft == null) return;
        var categoryLabels = categories();
        int navigationHeight = categoryLabels.size() * 22;
        var probe = SettingsLayout.of(width, height, navigationHeight, 0);
        var section = buildContent();
        var checkLabels = section.checks().stream().map(CheckItem::label).toList();
        var checkFlow = CheckFlow.layout(font, checkLabels,
            index -> section.checks().get(index).help() != null, probe.bodyWidth());
        int targetHeight;
        if (paginated()) {
            // A full-height panel keeps every control in place when the category or a rule value changes the content.
            targetHeight = height;
        } else {
            int leadGap = !section.rows().isEmpty() && checkFlow.lines() > 0 ? FLOW_GAP : 0;
            int trailGap = checkFlow.lines() > 0 && !section.trailingRows().isEmpty() ? FLOW_GAP : 0;
            int tailGap = checkFlow.lines() > 0 && section.trailingRows().isEmpty() ? FLOW_GAP : 0;
            int bodyHeight = (section.rows().size() + section.trailingRows().size()) * ROW_HEIGHT
                + leadGap + checkFlow.lines() * CheckFlow.LINE_HEIGHT + trailGap + tailGap;
            targetHeight = contentHeight(bodyHeight);
        }
        layout = SettingsLayout.of(width, height, navigationHeight, targetHeight);
        for (int i = 0; i < categoryLabels.size(); i++) {
            int selected = i;
            addKeyedWidget("category:" + i, MahjongButton.create(categoryLabels.get(i), ignored -> {
                category = selected;
                page = 0;
                rebuildWidgets();
            }).bounds(layout.left(), layout.contentTop() + i * 22, layout.rail(), 20)
                .build().navigation().selected(category == i));
        }
        int left = layout.bodyLeft();
        int span = layout.bodyWidth();
        int pageHeight = paginated()
            ? Math.max(ROW_HEIGHT, layout.paging() - layout.contentTop() - NOTICE_HEIGHT)
            : Integer.MAX_VALUE;
        var pageLines = paginate(section.rows().size(), checkFlow.lines(), section.trailingRows().size(), pageHeight);
        pages = pageLines.size();
        page = Math.clamp(page, 0, pages - 1);
        for (var line : pageLines.get(page)) {
            int y = layout.contentTop() + line.yOffset();
            if (line.kind() == LineKind.ROW) {
                section.rows().get(line.index()).accept(y);
            } else if (line.kind() == LineKind.TRAILING) {
                section.trailingRows().get(line.index()).accept(y);
            } else {
                for (int i = 0; i < section.checks().size(); i++) {
                    var place = checkFlow.items().get(i);
                    if (place.line() != line.index()) continue;
                    var item = section.checks().get(i);
                    Component narration = Component.translatable("settings.mchjong.toggle", item.label(),
                        Component.translatable(item.enabled() ? "rules.mchjong.yes" : "rules.mchjong.no"));
                    var button = addKeyedWidget(item.key(), MahjongButton.create(narration, ignored -> {
                        item.toggle().run();
                        rebuildWidgets();
                    }).bounds(left + place.x(), y, place.width(), CheckFlow.LINE_HEIGHT)
                        .build().check(item.label(), item.enabled()));
                    Component prefix = place.width() < MahjongButton.checkWidth(font, item.label()) ? item.label() : null;
                    bind(button, item.reason(), item.description(), prefix);
                    if (place.help()) {
                        addKeyedWidget("help:" + item.key(), item.help().create(left + place.helpX(), y));
                    }
                }
            }
        }
        if (paginated()) {
            var previous = addKeyedWidget("page:prev", MahjongButton.create(Component.translatable("rules.mchjong.previous"),
                ignored -> { page--; rebuildWidgets(); })
                .bounds(left, layout.paging(), 30, 20).build().shortCaption(Component.literal("‹")));
            previous.active = page > 0;
            reload = addKeyedWidget("reload", MahjongButton.create(Component.translatable("rules.mchjong.reload"),
                ignored -> reloadConfirmed())
                .bounds(left + 34, layout.paging(), span - 68, 20).build());
            var next = addKeyedWidget("page:next", MahjongButton.create(Component.translatable("rules.mchjong.next"),
                ignored -> { page++; rebuildWidgets(); })
                .bounds(left + span - 30, layout.paging(), 30, 20).build().shortCaption(Component.literal("›")));
            next.active = page + 1 < pages;
        } else {
            reload = addKeyedWidget("reload", MahjongButton.create(Component.translatable("rules.mchjong.reload"),
                ignored -> reloadConfirmed())
                .bounds(left, layout.paging(), span, 20).build());
        }
        int half = (layout.span() - 4) / 2;
        apply = addKeyedWidget("apply", MahjongButton.create(Component.translatable("rules.mchjong.apply"),
            ignored -> submit()).bounds(layout.left(), layout.footer(), half, 20).build().primary());
        cancel = addKeyedWidget("cancel", MahjongButton.create(Component.translatable("gui.cancel"),
            ignored -> onClose()).bounds(layout.left() + half + 4, layout.footer(), half, 20).build());
        updateControls();
    }

    private static List<List<PageLine>> paginate(int leadingRows, int checkLines, int trailingRows, int pageHeight) {
        var result = new ArrayList<List<PageLine>>();
        var current = new ArrayList<PageLine>();
        int y = 0;
        for (int i = 0; i < leadingRows; i++) {
            if (y > 0 && y + ROW_HEIGHT > pageHeight) {
                result.add(current);
                current = new ArrayList<>();
                y = 0;
            }
            current.add(new PageLine(LineKind.ROW, i, y));
            y += ROW_HEIGHT;
        }
        for (int line = 0; line < checkLines; line++) {
            int gap = line == 0 && y > 0 ? FLOW_GAP : 0;
            if (y > 0 && y + gap + CheckFlow.LINE_HEIGHT + FLOW_GAP > pageHeight) {
                result.add(current);
                current = new ArrayList<>();
                y = 0;
                gap = 0;
            }
            y += gap;
            current.add(new PageLine(LineKind.CHECK, line, y));
            y += CheckFlow.LINE_HEIGHT;
        }
        for (int i = 0; i < trailingRows; i++) {
            int gap = i == 0 && checkLines > 0 && y > 0 ? FLOW_GAP : 0;
            if (y > 0 && y + gap + ROW_HEIGHT > pageHeight) {
                result.add(current);
                current = new ArrayList<>();
                y = 0;
                gap = 0;
            }
            y += gap;
            current.add(new PageLine(LineKind.TRAILING, i, y));
            y += ROW_HEIGHT;
        }
        if (!current.isEmpty() || result.isEmpty()) result.add(current);
        return result;
    }

    private void reloadConfirmed() {
        if (pending != null) return;
        loadConfirmed();
        rebuildWidgets();
    }

    protected void updateControls() {
        if (draft == null) return;
        var room = room();
        for (var binding : bindings) {
            var reason = binding.reason().get();
            binding.widget().active = reason == null;
            if (binding.widget() instanceof MahjongEditBox field) field.setEditable(reason == null);
            Component tip = reason == null ? binding.help() : reason;
            if (binding.prefix() != null) {
                tip = tip == null ? binding.prefix() : binding.prefix().copy().append("\n").append(tip);
            }
            if (tip != null) binding.widget().setTooltip(Tooltip.create(tip));
            else if (binding.widget() instanceof MahjongButton button) button.clearTooltip();
            else binding.widget().setTooltip(null);
        }
        var reason = editReason(room);
        if (apply != null) apply.active = reason == null && canApply(room) && !draft.equals(original);
        if (reload != null) {
            reload.visible = stale(room) || rejected;
            reload.active = pending == null && room != null && room.variant() == variant();
        }
        if (cancel != null) {
            cancel.setMessage(Component.translatable(
                pending != null || rejected || room == null || !room.lobby() || !RoomLobby.host(room)
                    ? "gui.back" : "gui.cancel"));
        }
    }

    private void submit() {
        updateControls();
        if (apply == null || !apply.active || minecraft.getConnection() == null) return;
        pending = draft;
        pendingTicks = 0;
        sendRules(pending);
        updateControls();
    }

    @Override public void tick() {
        var room = room();
        if (minecraft.level == null || room == null || room.variant() != variant()
            || draft == null || baseline != null && !room.tableId().equals(baseline.tableId())) {
            onClose();
            return;
        }
        if (pending != null && ++pendingTicks > 200) {
            pending = null;
            rejected = true;
        }
        updateControls();
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (draft == null) {
            super.extractRenderState(graphics, mouseX, mouseY, partialTick);
            return;
        }
        updateControls();
        layout.paint(graphics, font, title);
        for (var label : labels) {
            MahjongUi.text(graphics, font, label.text(), label.x(), label.y(), label.width(), MahjongUi.TEXT, false);
            if (label.tooltip() != null && mouseX >= label.x() && mouseX < label.x() + label.width()
                && mouseY >= label.y() - 6 && mouseY < label.y() + 14) {
                graphics.setTooltipForNextFrame(font, label.tooltip(), mouseX, mouseY);
            }
        }
        int left = layout.bodyLeft();
        int span = layout.bodyWidth();
        if (paginated() && !reload.visible) {
            graphics.centeredText(font, (page + 1) + " / " + pages, left + span / 2, layout.paging() + 6, MahjongUi.MUTED);
        }
        var room = room();
        Component notice = rejected ? Component.translatable("rules.mchjong.rejected") : editReason(room);
        if (notice == null && invalid()) notice = Component.translatable("rules.mchjong.invalid");
        if (notice == null) notice = extraNotice(room);
        if (notice != null) {
            boolean error = rejected || stale(room) || invalid();
            MahjongUi.text(graphics, font, notice, left, layout.paging() - 14, span,
                error ? MahjongUi.NEGATIVE : MahjongUi.MUTED, false);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override public void onClose() {
        if (ClientVariantDefinitions.get(variant()) instanceof ChineseClientDefinition chinese) {
            minecraft.setScreen(chinese.afterRules(parent, table()));
        } else {
            minecraft.setScreen(minecraft.level == null || room() == null ? null : parent);
        }
    }
}
