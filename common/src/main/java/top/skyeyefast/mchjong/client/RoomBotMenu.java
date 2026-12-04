package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The roster's anchored list of computer player actions. */
final class RoomBotMenu extends AbstractContainerWidget {
    private static final int ROW = 20, INSET = 2, GAP = 2, SCROLLBAR = 6;
    private final Screen parent;
    private final List<MahjongButton> buttons = new ArrayList<>();
    private MahjongButton anchor;
    private int rows, first;
    private boolean scrolling;

    RoomBotMenu(Screen parent) {
        super(0, 0, 0, 0, Component.translatable("room.mchjong.choose_bot"), defaultSettings(0));
        this.parent = parent;
        visible = false;
    }

    void open(MahjongButton anchor, List<Component> labels, IntConsumer choose, int left, int top, int bottom) {
        int above = anchor.getY() - GAP - top, below = bottom - anchor.getBottom() - GAP;
        boolean upwards = below < labels.size() * ROW + 2 * INSET && above > below;
        rows = Math.min(labels.size(), ((upwards ? above : below) - 2 * INSET) / ROW);
        if (rows < 1) return;
        this.anchor = anchor;
        anchor.dropdownOpen(true);
        int scrollbar = rows < labels.size() ? SCROLLBAR : 0;
        var font = Minecraft.getInstance().font;
        int widest = labels.stream().mapToInt(font::width).max().orElse(0);
        width = Math.clamp(widest + 24 + 2 * INSET + scrollbar, anchor.getWidth(), anchor.getRight() - left);
        height = rows * ROW + 2 * INSET;
        setX(anchor.getRight() - width);
        setY(upwards ? anchor.getY() - GAP - height : anchor.getBottom() + GAP);
        int rowWidth = width - 2 * INSET - scrollbar;
        for (int index = 0; index < labels.size(); index++) {
            var label = labels.get(index);
            int choice = index;
            buttons.add(RoomLobbyControls.button(label, getX() + INSET, 0, rowWidth, ROW, () -> choose.accept(choice))
                .option(label, Component.empty()));
        }
        scrollTo(0);
        visible = true;
        parent.setFocused(this);
    }

    boolean dismiss() {
        if (!visible) return false;
        visible = scrolling = false;
        setFocused(null);
        buttons.clear();
        if (anchor != null) anchor.dropdownOpen(false);
        parent.setFocused(anchor);
        parent.setDragging(false);
        anchor = null;
        return true;
    }

    @Override protected int contentHeight() { return buttons.size() * ROW + 2 * INSET; }
    @Override public List<MahjongButton> children() { return buttons; }
    @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) { return null; }

    @Override public void setFocused(boolean focused) {
        // This version clears the focused row when the screen briefly returns focus to the clicked anchor.
        if (focused && visible && getFocused() == null) setFocused(buttons.get(first));
        else super.setFocused(focused);
    }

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
        graphics.nextStratum();
        MahjongUi.groove(graphics, getX(), getY(), width, height);
        for (int index = first; index < first + rows; index++)
            buttons.get(index).extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (maximum() > 0) {
            int thumb = thumbHeight(), top = getY() + INSET;
            MahjongUi.scrollThumb(graphics, getRight() - INSET - 2, top, rows * ROW,
                top + first * (rows * ROW - thumb) / maximum(), thumb);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!visible) return false;
        double x = event.x(), y = event.y();
        int button = event.button();
        if (anchor.mouseClicked(event, doubleClick)) return true;
        if (!isMouseOver(x, y)) dismiss();
        else if (button == 0) {
            if (maximum() > 0 && x >= getRight() - INSET - SCROLLBAR) {
                scrolling = true;
                parent.setDragging(true);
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
            case GLFW.GLFW_KEY_TAB -> event.hasShiftDown() ? -1 : 1;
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
}
