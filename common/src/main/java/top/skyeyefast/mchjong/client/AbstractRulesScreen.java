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
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Shared draft, server acknowledgement, category rail and footer chrome for editable rule screens. */
abstract class AbstractRulesScreen<R> extends Screen implements TableChildScreen {
    protected record Label(Component text, Component tooltip, int x, int y, int width) {}
    protected record Binding(AbstractWidget widget, Supplier<Component> reason, Component help) {}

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
    protected abstract List<IntConsumer> buildRows();
    protected abstract void sendRules(R proposed);

    protected boolean paginated() { return !categories().isEmpty(); }
    protected int contentHeight(int rowCount) { return rowCount * 24 + 14; }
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

    protected final <W extends AbstractWidget> W bind(W widget, Supplier<Component> reason, Component help) {
        bindings.add(new Binding(widget, reason, help));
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
        bindings.clear();
        labels.clear();
        if (draft == null) return;
        var categoryLabels = categories();
        var rows = buildRows();
        layout = SettingsLayout.of(width, height, categoryLabels.size() * 22, contentHeight(rows.size()));
        for (int i = 0; i < categoryLabels.size(); i++) {
            int selected = i;
            addRenderableWidget(MahjongButton.create(categoryLabels.get(i), ignored -> {
                category = selected;
                page = 0;
                init();
            }).bounds(layout.left(), layout.contentTop() + i * 22, layout.rail(), 20)
                .build().navigation().selected(category == i));
        }
        int capacity = Math.max(1, (layout.paging() - layout.contentTop() - 14) / 24);
        pages = paginated() ? Math.max(1, (rows.size() + capacity - 1) / capacity) : 1;
        page = Math.clamp(page, 0, pages - 1);
        int start = paginated() ? page * capacity : 0;
        int end = paginated() ? Math.min(rows.size(), start + capacity) : rows.size();
        for (int i = start; i < end; i++) {
            rows.get(i).accept(layout.contentTop() + (i - start) * 24);
        }
        int left = layout.bodyLeft();
        int span = layout.bodyWidth();
        if (paginated()) {
            var previous = addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.previous"),
                ignored -> { page--; init(); })
                .bounds(left, layout.paging(), 30, 20).build().shortCaption(Component.literal("‹")));
            previous.active = page > 0;
            var next = addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.next"),
                ignored -> { page++; init(); })
                .bounds(left + span - 30, layout.paging(), 30, 20).build().shortCaption(Component.literal("›")));
            next.active = page + 1 < pages;
            reload = addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.reload"),
                ignored -> reloadConfirmed())
                .bounds(left + 34, layout.paging(), span - 68, 20).build());
        } else {
            reload = addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.reload"),
                ignored -> reloadConfirmed())
                .bounds(left, layout.paging(), span, 20).build());
        }
        int half = (layout.span() - 4) / 2;
        apply = addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.apply"),
            ignored -> submit()).bounds(layout.left(), layout.footer(), half, 20).build().primary());
        cancel = addRenderableWidget(MahjongButton.create(Component.translatable("gui.cancel"),
            ignored -> onClose()).bounds(layout.left() + half + 4, layout.footer(), half, 20).build());
        updateControls();
    }

    private void reloadConfirmed() {
        if (pending != null) return;
        loadConfirmed();
        init();
    }

    protected void updateControls() {
        if (draft == null) return;
        var room = room();
        for (var binding : bindings) {
            var reason = binding.reason().get();
            binding.widget().active = reason == null;
            if (binding.widget() instanceof MahjongEditBox field) field.setEditable(reason == null);
            Component tip = reason == null ? binding.help() : reason;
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
