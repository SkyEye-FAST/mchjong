package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/**
 * Where an expanded settlement goes, for every variant: one wooden panel over the table, the page tabs at its top left
 * in the toolbar's row, the settlement in the middle, and along its foot the button back to the table at the left and
 * the primary action at the right. Units are canvas pixels; {@code scale} is {@link TableCanvas#interfaceScale}.
 */
record ResultFrame(int width, int height, float scale, int toolbarLeft) {
    ResultFrame(int width, int height, float scale) { this(width, height, scale, width); }

    private int units(float value) { return Math.round(value * scale); }

    int left() { return units(14); }
    int right() { return width - units(14); }
    /** The toolbar's row, shared by the page tabs. */
    int top() { return units(8); }
    int tabHeight() { return units(20); }

    /** Width of each of {@code tabs} page tabs; together they stay left of the midpoint and the top-right toolbar. */
    int tabWidth(int tabs) {
        int tabRight = Math.min(width / 2, toolbarLeft - units(4));
        return Math.max(1, Math.min(units(84), ((tabRight - left()) - (tabs - 1) * units(5)) / Math.max(1, tabs)));
    }
    int tabX(int index, int tabs) { return left() + index * (tabWidth(tabs) + units(5)); }

    int footer() { return height - units(28); }
    int footerHeight() { return units(20); }

    /** The settlement between the tabs and the foot. */
    ScreenRectangle body() {
        int top = top() + tabHeight() + units(8);
        return new ScreenRectangle(left(), top, right() - left(), footer() - units(8) - top);
    }

    ScreenRectangle tableButton() { return new ScreenRectangle(left(), footer(), units(100), footerHeight()); }

    ScreenRectangle primary() {
        int span = Math.min(units(170), (right() - left()) / 2);
        return new ScreenRectangle(right() - span, footer(), span, footerHeight());
    }

    /** The panel behind everything above, drawn before the widgets. */
    void paint(GuiGraphicsExtractor graphics) {
        graphics.pose().pushMatrix();
        graphics.pose().scale(scale, scale);
        MahjongUi.panel(graphics, 4, 2, (int) (width / scale) - 8, (int) (height / scale) - 4);
        graphics.pose().popMatrix();
    }
}
