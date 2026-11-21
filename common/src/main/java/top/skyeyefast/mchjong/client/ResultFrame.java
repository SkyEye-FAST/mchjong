package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/**
 * Where an expanded settlement goes, for every variant: one wooden panel over the table, the page tabs at its top left
 * in the toolbar's row, the settlement in the middle, and along its foot the button back to the table at the left and
 * the primary action at the right. Units are canvas pixels; {@code scale} is 2 in the immersive view.
 */
record ResultFrame(int width, int height, int scale) {
    int left() { return 14 * scale; }
    int right() { return width - 14 * scale; }
    /** The toolbar's row, shared by the page tabs. */
    int top() { return 8 * scale; }
    int tabHeight() { return 22 * scale; }

    /** Width of each of {@code tabs} page tabs; together they keep to the left half so the toolbar keeps the right. */
    int tabWidth(int tabs) { return Math.min(84 * scale, ((width / 2 - left()) - (tabs - 1) * 5 * scale) / Math.max(1, tabs)); }
    int tabX(int index, int tabs) { return left() + index * (tabWidth(tabs) + 5 * scale); }

    int footer() { return height - 32 * scale; }
    int footerHeight() { return 24 * scale; }

    /** The settlement between the tabs and the foot. */
    ScreenRectangle body() {
        int top = top() + tabHeight() + 8 * scale;
        return new ScreenRectangle(left(), top, right() - left(), footer() - 8 * scale - top);
    }

    ScreenRectangle tableButton() { return new ScreenRectangle(left(), footer(), 100 * scale, footerHeight()); }

    ScreenRectangle primary() {
        int span = Math.min(170 * scale, (right() - left()) / 2);
        return new ScreenRectangle(right() - span, footer(), span, footerHeight());
    }

    /** The panel behind everything above, drawn before the widgets. */
    void paint(GuiGraphics graphics) {
        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, 1);
        MahjongUi.panel(graphics, 4, 2, width / scale - 8, height / scale - 4);
        graphics.pose().popPose();
    }
}
