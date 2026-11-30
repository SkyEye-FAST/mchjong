package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Scrolls whole rows while keeping each rule a native, independently focusable button. The list takes the height it is
 * given rather than the height of its rules: when more rules exist than fit, the next one peeks out cut off below the
 * last whole row, beside a thin brass scroll thumb.
 */
public final class RoomVariantList extends AbstractWidget {
    static final int ROW = 26;
    /** Width kept free at the right for the scroll thumb when the rules do not all fit. */
    static final int SCROLLBAR = 6;
    private static final int TILE = 22;
    private final List<MahjongButton> buttons;
    private final IntConsumer changed;
    private final int rows;
    private int first;

    RoomVariantList(int x, int y, int width, int height, List<MahjongButton> buttons, int first, IntConsumer changed) {
        super(x, y, width, Math.max(ROW, height), Component.empty());
        this.buttons = buttons;
        this.changed = changed;
        rows = Math.max(1, this.height / ROW);
        scrollTo(first);
    }

    void reveal(int index) {
        if (index < first) scrollTo(index);
        else if (index >= first + rows) scrollTo(index - rows + 1);
    }

    public List<MahjongButton> children() { return buttons; }

    private int maximum() { return Math.max(0, buttons.size() - rows); }
    private int thumbHeight() { return Math.max(12, height * rows / buttons.size()); }

    private void scrollTo(int row) {
        first = Math.clamp(row, 0, maximum());
        for (int index = 0; index < buttons.size(); index++) {
            var button = buttons.get(index);
            button.visible = index >= first && index < first + rows;
            button.setX(getX());
            button.setY(getY() + 2 + (index - first) * ROW);
            button.setWidth(width - (maximum() > 0 ? SCROLLBAR : 0));
            button.setHeight(TILE);
            if (!button.visible) button.setFocused(false);
        }
        changed.accept(first);
    }

    @Override protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (maximum() == 0) return;
        // The next rule peeks out below the last whole row, cut at the list's lower edge.
        int peekTop = getY() + 2 + rows * ROW;
        if (first + rows < buttons.size() && peekTop < getY() + height) {
            MahjongUi.scissor(graphics, getX() - 2, getY(), getX() + width, getY() + height);
            MahjongUi.tile(graphics, getX(), peekTop, width - SCROLLBAR, TILE, MahjongUi.Style.DOWN, false, false, false);
            graphics.disableScissor();
        }
        int thumb = thumbHeight(), top = getY() + first * (height - thumb) / maximum();
        MahjongUi.scrollThumb(graphics, getX() + width - 2, getY(), height, top, thumb);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!isMouseOver(x, y) || maximum() == 0 || vertical == 0) return false;
        scrollTo(first - (int) Math.copySign(Math.max(1, Math.abs(Math.round(vertical))), vertical));
        return true;
    }

    private void scrollAt(double y) {
        scrollTo((int) Math.round((y - getY() - thumbHeight() / 2.0) * maximum() / (height - thumbHeight())));
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0 || maximum() == 0 || !isMouseOver(event.x(), event.y()) || event.x() < getX() + width - SCROLLBAR) return false;
        scrollAt(event.y());
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (event.button() != 0 || maximum() == 0) return false;
        scrollAt(event.y());
        return true;
    }

    @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) { return null; }
    @Override public NarrationPriority narrationPriority() { return NarrationPriority.NONE; }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) {}
}
