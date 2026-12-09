package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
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
    private boolean scrolling;

    RoomVariantList(int x, int y, int width, int height, List<MahjongButton> buttons, int first, IntConsumer changed) {
        super(x, y, width, Math.max(ROW, height), Component.empty());
        this.buttons = buttons;
        this.changed = changed;
        // Row n ends at y + 2 + (n - 1) * ROW + TILE = y + n * ROW - 2, so the bottom gap is not required for the last whole row.
        rows = Math.max(1, (this.height + 2) / ROW);
        scrollTo(first);
    }

    void reveal(int index) {
        if (index < first) scrollTo(index);
        else if (index >= first + rows) scrollTo(index - rows + 1);
    }

    public List<MahjongButton> children() { return buttons; }

    private int maximum() { return Math.max(0, buttons.size() - rows); }
    private int thumbHeight() { return Math.max(12, height * rows / buttons.size()); }

    /** The next rule peeking out below the last whole row, or {@code null} when no clipped row is visible. */
    private MahjongButton peek() {
        int peekTop = getY() + rows * ROW;
        return maximum() > 0 && first + rows < buttons.size() && peekTop < getY() + height ? buttons.get(first + rows) : null;
    }

    private void scrollTo(int row) {
        first = Math.clamp(row, 0, maximum());
        for (int index = 0; index < buttons.size(); index++) {
            var button = buttons.get(index);
            button.setVisible(index >= first && index < first + rows);
            button.setX(getX());
            button.setY(getY() + 2 + (index - first) * ROW);
            button.setWidth(width - (maximum() > 0 ? SCROLLBAR : 0));
            button.setHeight(TILE);
            if (!button.isVisible()) button.setFocused(false);
        }
        changed.accept(first);
    }

    @Override protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        if (maximum() == 0) return;
        // The next rule peeks out below the last whole row, cut at the list's lower edge.
        var peek = peek();
        if (peek != null) {
            MahjongUi.scissor(graphics, getX() - 2, getY(), getX() + width - 2, getY() + height);
            peek.setVisible(true);
            try {
                boolean inside = isMouseOver(mouseX, mouseY) && mouseX < getX() + width - SCROLLBAR;
                if (inside) peek.extractRenderState(graphics);
                else graphics.extractWithoutMouse(() -> peek.extractRenderState(graphics));
            } finally {
                if (peek() == peek) peek.setVisible(false);
                graphics.disableScissor();
            }
        }
        int thumb = thumbHeight(), top = getY() + first * (height - thumb) / maximum();
        MahjongUi.scrollThumb(graphics, getX() + width - 2, getY(), height, top, thumb);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!isActive() || !areCoordinatesInRectangle(x, y) || maximum() == 0 || vertical == 0) return false;
        scrollTo(first - (int) Math.copySign(Math.max(1, Math.abs(Math.round(vertical))), vertical));
        return true;
    }

    private void scrollAt(double y) {
        scrollTo((int) Math.round((y - getY() - thumbHeight() / 2.0) * maximum() / (height - thumbHeight())));
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x(), y = event.y(); int button = event.button();
        if (button != 0 || maximum() == 0 || !isActive() || !areCoordinatesInRectangle(x, y)) return false;
        if (x >= getX() + width - SCROLLBAR) {
            scrolling = true;
            scrollAt(y);
            return true;
        }
        var peek = peek();
        if (peek != null && y >= peek.getY() - 2 && y < getY() + height && x >= peek.getX() && x < peek.getRight()) {
            scrollTo(first + 1);
            return true;
        }
        return false;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (event.button() != 0 || !scrolling || maximum() == 0) return false;
        scrollAt(event.y());
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() != 0 || !scrolling) return false;
        scrolling = false;
        return true;
    }

    @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) { return null; }
    @Override public NarrationPriority narrationPriority(NarrationTrigger trigger) { return NarrationPriority.NONE; }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) {}
}
