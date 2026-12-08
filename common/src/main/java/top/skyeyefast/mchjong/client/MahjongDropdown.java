package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * A list of choices anchored to the dropdown button that opens it: below the button, or above it when there is more
 * room there, scrolling when the choices do not fit. The current choice carries a check mark, and a choice that cannot
 * be taken now is disabled with its reason as the tooltip. Clicking outside the list or on its button closes it.
 * A screen that hosts the list among its own widgets forwards input to it first; any other screen opens it with
 * {@link #open}, which keeps that screen drawn beneath the list.
 */
final class MahjongDropdown extends AbstractWidget implements ContainerEventHandler {
    private static final int ROW = 20, INSET = 2, GAP = 2, SCROLLBAR = 6;
    private final Screen host;
    private final Runnable closed;
    private final List<MahjongButton> buttons = new ArrayList<>();
    private MahjongButton anchor;
    private GuiEventListener focused;
    private boolean dragging;
    private int rows, first, selected;
    private boolean scrolling;

    /** {@code closed} runs after the list closes; the host then has its focus back on the anchor. */
    MahjongDropdown(Screen host, Component title, Runnable closed) {
        super(0, 0, 0, 0, title);
        this.host = host;
        this.closed = closed;
        visible = false;
    }

    /**
     * Opens the choices from {@code anchor} over {@code parent} and returns there once a choice is made or the list is
     * dismissed. {@code selected} is the current choice, or -1; {@code unavailable} gives the reason a choice cannot be
     * taken now, or {@code null}. The chosen index is reported before {@code parent} is shown and laid out again.
     */
    static void open(Screen parent, MahjongButton anchor, Component title, List<Component> labels, int selected,
                     IntConsumer choose, IntFunction<Component> unavailable) {
        Minecraft.getInstance().setScreen(new Overlay(parent, anchor, title, labels, selected, choose, unavailable));
    }

    /**
     * Shows the list beside {@code anchor}, within {@code top} and {@code bottom} and no further left than
     * {@code left}. A list too long for the space scrolls.
     */
    void open(MahjongButton anchor, List<Component> labels, int selected, IntConsumer choose, IntFunction<Component> unavailable,
              int left, int top, int bottom) {
        int above = anchor.getY() - GAP - top, below = bottom - anchor.getBottom() - GAP;
        boolean upwards = below < labels.size() * ROW + 2 * INSET && above > below;
        rows = Math.min(labels.size(), ((upwards ? above : below) - 2 * INSET) / ROW);
        if (rows < 1) return;
        this.anchor = anchor;
        this.selected = selected;
        anchor.dropdownOpen(true);
        int scrollbar = rows < labels.size() ? SCROLLBAR : 0;
        var font = Minecraft.getInstance().font;
        int widest = labels.stream().mapToInt(font::width).max().orElse(0);
        // A list from a settings row hangs under the row's value; one from a dropdown button is at least as wide as it.
        int minimum = anchor.optionRow() ? 0 : anchor.getWidth();
        width = Math.clamp(widest + 32 + 2 * INSET + scrollbar, minimum, anchor.getRight() - left);
        height = rows * ROW + 2 * INSET;
        setX(anchor.getRight() - width);
        setY(upwards ? anchor.getY() - GAP - height : anchor.getBottom() + GAP);
        int rowWidth = width - 2 * INSET - scrollbar;
        for (int index = 0; index < labels.size(); index++) {
            var label = labels.get(index);
            int choice = index;
            var button = RoomLobbyControls.button(label, getX() + INSET, 0, rowWidth, ROW, () -> { choose.accept(choice); dismiss(); })
                .option(label, Component.empty());
            var reason = unavailable == null ? null : unavailable.apply(index);
            button.active = reason == null;
            if (reason != null) button.setTooltip(Tooltip.create(reason));
            buttons.add(button);
        }
        scrollTo(Math.max(0, selected - rows + 1));
        setFocused(buttons.get(Math.clamp(selected, first, first + rows - 1)));
        visible = true;
        host.setFocused(this);
    }

    /** Closes the list if it is open; returns whether it was. */
    boolean dismiss() {
        if (!visible) return false;
        visible = scrolling = dragging = false;
        setFocused(null);
        buttons.clear();
        if (anchor != null) anchor.dropdownOpen(false);
        host.setFocused(anchor);
        host.setDragging(false);
        anchor = null;
        closed.run();
        return true;
    }

    @Override public boolean isDragging() { return dragging; }
    @Override public void setDragging(boolean dragging) { this.dragging = dragging; }
    @Override public GuiEventListener getFocused() { return focused; }
    @Override public void setFocused(GuiEventListener focused) {
        if (this.focused != null) this.focused.setFocused(false);
        this.focused = focused;
        if (focused != null) focused.setFocused(true);
    }
    @Override public List<MahjongButton> children() { return buttons; }
    @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) { return null; }

    private int maximum() { return buttons.size() - rows; }
    private int thumbHeight() { return Math.max(12, rows * ROW * rows / buttons.size()); }

    private void scrollTo(int row) {
        first = Math.clamp(row, 0, maximum());
        for (int index = 0; index < buttons.size(); index++) {
            var button = buttons.get(index);
            button.visible = index >= first && index < first + rows;
            button.setY(getY() + INSET + (index - first) * ROW);
        }
        int focused = buttons.indexOf(getFocused());
        if (focused >= 0 && !buttons.get(focused).visible)
            setFocused(buttons.get(Math.clamp(focused, first, first + rows - 1)));
    }

    private void scrollAt(double y) {
        int thumb = thumbHeight();
        scrollTo((int) Math.round((y - getY() - INSET - thumb / 2.0) * maximum() / (rows * ROW - thumb)));
    }

    @Override protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // Draw on the next stratum so the menu covers the host's text shadows while staying below tooltips.
        graphics.nextStratum();
        graphics.fill(getX() + 2, getY() + 2, getRight() + 2, getBottom() + 2, MahjongUi.SHADOW);
        MahjongUi.felt(graphics, getX(), getY(), width, height);
        graphics.outline(getX(), getY(), width, height, MahjongUi.TILE_EDGE);
        for (int index = first; index < first + rows; index++) {
            var button = buttons.get(index);
            button.extractRenderState(graphics, mouseX, mouseY, partialTick);
            if (index == selected)
                MahjongUi.icon(graphics, "check", button.getRight() - 15, button.getY() + (ROW - 6) / 2, 7, 6, MahjongUi.ACCENT);
        }
        if (maximum() > 0) {
            int thumb = thumbHeight(), top = getY() + INSET;
            MahjongUi.scrollThumb(graphics, getRight() - INSET - 2, top, rows * ROW,
                top + first * (rows * ROW - thumb) / maximum(), thumb);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!visible) return false;
        double x = event.x(), y = event.y();
        if (anchor.isMouseOver(x, y)) {
            anchor.playDownSound(Minecraft.getInstance().getSoundManager());
            dismiss();
        } else if (!isMouseOver(x, y)) dismiss();
        else if (event.button() == 0) {
            if (maximum() > 0 && x >= getRight() - INSET - SCROLLBAR) {
                scrolling = true;
                host.setDragging(true);
                scrollAt(y);
            } else {
                for (int index = first; index < first + rows; index++)
                    if (buttons.get(index).mouseClicked(event, doubleClick)) break;
            }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!visible) return false;
        if (maximum() > 0 && vertical != 0 && isMouseOver(x, y))
            scrollTo(first - (int) Math.copySign(Math.max(1, Math.abs(Math.round(vertical))), vertical));
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (event.button() != 0 || !scrolling) return false;
        scrollAt(event.y());
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() != 0 || !scrolling) return false;
        scrolling = false;
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int step = switch (key) {
            case GLFW.GLFW_KEY_UP -> -1;
            case GLFW.GLFW_KEY_DOWN -> 1;
            case GLFW.GLFW_KEY_TAB -> MahjongUi.shiftDown() ? -1 : 1;
            default -> 0;
        };
        if (step != 0) {
            int next = buttons.indexOf(getFocused()) + step;
            next = key == GLFW.GLFW_KEY_TAB ? Math.floorMod(next, buttons.size()) : Math.clamp(next, 0, buttons.size() - 1);
            if (next < first) scrollTo(next);
            else if (next >= first + rows) scrollTo(next - rows + 1);
            setFocused(buttons.get(next));
        } else super.keyPressed(event);
        return true;
    }

    @Override protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
        int index = buttons.indexOf(getFocused());
        if (Minecraft.getInstance().getLastInputType().isMouse()) {
            for (int row = first; row < first + rows; row++) {
                if (buttons.get(row).isHovered()) {
                    index = row;
                    break;
                }
            }
        }
        if (index >= 0) narrate(output, index);
    }

    private void narrate(NarrationElementOutput output, int index) {
        output.add(NarratedElementType.POSITION, Component.translatable("narrator.position.object_list", index + 1, buttons.size()));
        buttons.get(index).updateNarration(output.nest());
    }

    /**
     * The list opened from a screen that does not host it: that screen stays drawn beneath without hover, and keeps
     * ticking so it can follow its state or close.
     */
    private static final class Overlay extends Screen implements TableChildScreen {
        private final Screen parent;
        private final MahjongButton anchor;
        private final List<Component> labels;
        private final int selected;
        private final IntConsumer choose;
        private final IntFunction<Component> unavailable;
        private MahjongDropdown list;
        private int chosen = -1;

        Overlay(Screen parent, MahjongButton anchor, Component title, List<Component> labels, int selected,
                IntConsumer choose, IntFunction<Component> unavailable) {
            super(title);
            this.parent = parent; this.anchor = anchor; this.labels = List.copyOf(labels);
            this.selected = selected; this.choose = choose; this.unavailable = unavailable;
        }

        @Override public Screen parent() { return parent; }
        @Override public boolean isPauseScreen() { return parent.isPauseScreen(); }
        @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

        @Override protected void init() {
            list = new MahjongDropdown(this, title, this::close);
            list.open(anchor, labels, selected, index -> chosen = index, unavailable, 0, 0, height);
            if (!list.visible) { close(); return; }
            addRenderableWidget(list);
        }

        /** Applies the choice before the parent lays itself out again, unless the choice opened another screen. */
        private void close() {
            if (minecraft.screen != this) return;
            if (chosen >= 0) choose.accept(chosen);
            if (minecraft.screen == this) minecraft.setScreen(parent);
        }

        @Override public void tick() { parent.tick(); }
        // The parent lays itself out again at a new size, which moves the anchor.
        @Override public void resize(int width, int height) {
            if (width != this.width || height != this.height) minecraft.setScreen(parent);
        }
        @Override public void onClose() { list.dismiss(); }

        @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            parent.extractRenderState(graphics, -1, -1, partialTick);
            super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }

        @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { return list.mouseClicked(event, doubleClick); }
        @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
            return list.mouseScrolled(x, y, horizontal, vertical);
        }
    }
}
