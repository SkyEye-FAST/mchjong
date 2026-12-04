package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/** The roster's anchored list of computer player actions. */
final class RoomBotMenu extends AbstractWidget {
    private static final int ROW = 20, INSET = 2, GAP = 2, SCROLLBAR = 6;
    private final Screen parent;
    private final List<MahjongButton> buttons = new ArrayList<>();
    private MahjongButton anchor;
    private MahjongButton focusedRow;
    private int rows, first;
    private boolean scrolling;

    RoomBotMenu(Screen parent) {
        super(0, 0, 0, 0, Component.translatable("room.mchjong.choose_bot"));
        this.parent = parent;
        visible = false;
    }

    void open(MahjongButton anchor, List<Component> labels, IntConsumer choose, int left, int top, int bottom) {
        int anchorRight = anchor.getX() + anchor.getWidth(), anchorBottom = anchor.getY() + anchor.getHeight();
        int above = anchor.getY() - GAP - top, below = bottom - anchorBottom - GAP;
        boolean upwards = below < labels.size() * ROW + 2 * INSET && above > below;
        rows = Math.min(labels.size(), ((upwards ? above : below) - 2 * INSET) / ROW);
        if (rows < 1) return;
        this.anchor = anchor;
        anchor.dropdownOpen(true);
        int scrollbar = rows < labels.size() ? SCROLLBAR : 0;
        var font = Minecraft.getInstance().font;
        int widest = labels.stream().mapToInt(font::width).max().orElse(0);
        width = Mth.clamp(widest + 24 + 2 * INSET + scrollbar, anchor.getWidth(), anchorRight - left);
        height = rows * ROW + 2 * INSET;
        setX(anchorRight - width);
        setY(upwards ? anchor.getY() - GAP - height : anchorBottom + GAP);
        int rowWidth = width - 2 * INSET - scrollbar;
        for (int index = 0; index < labels.size(); index++) {
            var label = labels.get(index);
            int choice = index;
            buttons.add(RoomLobbyControls.button(label, getX() + INSET, 0, rowWidth, ROW, () -> choose.accept(choice))
                .option(label, Component.empty()));
        }
        scrollTo(0);
        focusRow(buttons.get(0));
        visible = true;
        parent.setFocused(this);
    }

    boolean dismiss() {
        if (!visible) return false;
        visible = scrolling = false;
        focusRow(null);
        buttons.clear();
        if (anchor != null) anchor.dropdownOpen(false);
        parent.setFocused(anchor);
        parent.setDragging(false);
        anchor = null;
        return true;
    }

    private void focusRow(MahjongButton row) {
        if (focusedRow != null) focusedRow.setFocused(false);
        focusedRow = row;
        if (row != null) row.setFocused(true);
    }
    @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) { return null; }

    private int maximum() { return buttons.size() - rows; }
    private int thumbHeight() { return Math.max(12, rows * ROW * rows / buttons.size()); }

    private void scrollTo(int row) {
        first = Mth.clamp(row, 0, maximum());
        for (int index = 0; index < buttons.size(); index++) {
            var button = buttons.get(index);
            button.visible = index >= first && index < first + rows;
            button.setY(getY() + INSET + (index - first) * ROW);
        }
        int focused = buttons.indexOf(focusedRow);
        if (focused >= 0 && !buttons.get(focused).visible)
            focusRow(buttons.get(Mth.clamp(focused, first, first + rows - 1)));
    }

    private void scrollAt(double y) {
        int thumb = thumbHeight();
        scrollTo((int) Math.round((y - getY() - INSET - thumb / 2.0) * maximum() / (rows * ROW - thumb)));
    }

    @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.pose().pushPose();
        // Cover the lobby's text shadows while staying below vanilla tooltips.
        graphics.pose().translate(0, 0, 200);
        MahjongUi.groove(graphics, getX(), getY(), width, height);
        for (int index = first; index < first + rows; index++) buttons.get(index).render(graphics, mouseX, mouseY, partialTick);
        if (maximum() > 0) {
            int thumb = thumbHeight(), top = getY() + INSET;
            MahjongUi.scrollThumb(graphics, getX() + width - INSET - 2, top, rows * ROW,
                top + first * (rows * ROW - thumb) / maximum(), thumb);
        }
        graphics.pose().popPose();
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (!visible) return false;
        if (anchor.mouseClicked(x, y, button)) return true;
        if (!isMouseOver(x, y)) dismiss();
        else if (button == 0) {
            if (maximum() > 0 && x >= getX() + width - INSET - SCROLLBAR) {
                scrolling = true;
                parent.setDragging(true);
                scrollAt(y);
            } else {
                for (int index = first; index < first + rows; index++)
                    if (buttons.get(index).mouseClicked(x, y, button)) break;
            }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double vertical) {
        if (!visible) return false;
        if (maximum() > 0 && vertical != 0 && isMouseOver(x, y))
            scrollTo(first - (int) Math.copySign(Math.max(1, Math.abs(Math.round(vertical))), vertical));
        return true;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0 || !scrolling) return false;
        scrollAt(y);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button != 0) return false;
        parent.setDragging(false);
        scrolling = false;
        return true;
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        int step = switch (key) {
            case GLFW.GLFW_KEY_UP -> -1;
            case GLFW.GLFW_KEY_DOWN -> 1;
            case GLFW.GLFW_KEY_TAB -> Screen.hasShiftDown() ? -1 : 1;
            default -> 0;
        };
        if (step != 0) {
            int next = buttons.indexOf(focusedRow) + step;
            next = key == GLFW.GLFW_KEY_TAB ? Math.floorMod(next, buttons.size()) : Mth.clamp(next, 0, buttons.size() - 1);
            if (next < first) scrollTo(next);
            else if (next >= first + rows) scrollTo(next - rows + 1);
            focusRow(buttons.get(next));
        } else if (focusedRow != null) focusedRow.keyPressed(key, scanCode, modifiers);
        return true;
    }

    @Override protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
        int index = buttons.indexOf(focusedRow);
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
