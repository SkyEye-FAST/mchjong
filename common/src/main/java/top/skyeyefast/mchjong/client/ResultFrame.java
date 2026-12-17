package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

/**
 * Where an expanded settlement goes, for every variant: one wooden panel over the table, the page tabs at its top left
 * in the toolbar's row, the settlement in the middle, and along its foot the button back to the table at the left and
 * the primary action at the right. The point changes keep this layout without the panel. Units are canvas pixels;
 * {@code scale} is {@link TableCanvas#interfaceScale}.
 */
record ResultFrame(int width, int height, float scale, int toolbarLeft, boolean stackedTabs) {
    ResultFrame(int width, int height, float scale) { this(width, height, scale, width); }
    ResultFrame(int width, int height, float scale, int toolbarLeft) { this(width, height, scale, toolbarLeft, false); }

    private int units(float value) { return Math.round(value * scale); }

    /** Where the panel's content begins on either axis: past the window margin, the frame and its clear felt. */
    static int contentStart(float scale) { return (int) Math.ceil(MahjongUi.PANEL_CONTENT_MARGIN * scale); }
    /** Where the panel's content ends on an axis {@code length} pixels long; the panel covers whole interface units. */
    static int contentEnd(int length, float scale) {
        int wholeUnits = (int) (length / scale);
        return (int) ((wholeUnits - MahjongUi.PANEL_CONTENT_MARGIN) * scale);
    }

    int left() { return contentStart(scale); }
    int right() { return contentEnd(width, scale); }
    /** The toolbar's row, shared by the page tabs. */
    int top() { return contentStart(scale); }
    /** Leaves room for the selected tile to lift. */
    int tabTop() { return top() + (stackedTabs ? units(24) : 2); }
    int tabHeight() { return units(stackedTabs ? 16 : 20); }

    static Component tabLabel(TableResults.Page page) {
        return Component.translatable("ui.mchjong.result_page." + page.ordinal());
    }

    static Component shortTabLabel(TableResults.Page page) {
        return page == TableResults.Page.PAYMENTS ? tabLabel(page)
            : Component.translatable("ui.mchjong.result_page." + page.ordinal() + ".short");
    }

    /** Move the tabs below the toolbar when even their compact labels would be lost. */
    ResultFrame fitTabs(Font font, List<TableResults.Page> pages) {
        int span = tabWidth(font, pages, scale);
        for (var page : pages) {
            if (page != TableResults.Page.PAYMENTS && units(font.width(shortTabLabel(page))) + MahjongButton.CAPTION_PADDING > span)
                return new ResultFrame(width, height, scale, right() + units(4), true);
        }
        return this;
    }

    /** The nonempty set of page tabs shares one width, fitted to the captions and limited by the toolbar. */
    int tabWidth(Font font, List<TableResults.Page> pages, float textScale) {
        int widest = 0;
        for (var page : pages) widest = Math.max(widest, font.width(tabLabel(page)));
        int preferred = (int) Math.ceil(widest * textScale) + MahjongButton.CAPTION_PADDING + units(2);
        int available = toolbarLeft - units(4) - left() - (pages.size() - 1) * units(5);
        return Math.max(1, Math.min(preferred, available / pages.size()));
    }
    int tabX(int index, int tabWidth) { return left() + index * (tabWidth + units(5)); }

    int footer() { return contentEnd(height, scale) - footerHeight(); }
    int footerHeight() { return units(20); }

    /** The settlement between the tabs and the foot. */
    ScreenRectangle body() {
        int top = tabTop() + tabHeight() + units(stackedTabs ? 4 : 8);
        return new ScreenRectangle(left(), top, right() - left(), footer() - units(stackedTabs ? 6 : 8) - top);
    }

    record Footer(ScreenRectangle table, ScreenRectangle calculator, ScreenRectangle drawer, ScreenRectangle primary) {}

    /** Reserve a share of the footer for every visible action before widening the primary button. */
    Footer buttons(int calculatorWidth, int drawerWidth) {
        int count = 2 + (calculatorWidth > 0 ? 1 : 0) + (drawerWidth > 0 ? 1 : 0);
        int gap = units(6), available = right() - left() - (count - 1) * gap;
        int share = available / count;
        int tableWidth = Math.min(units(100), share);
        drawerWidth = Math.min(drawerWidth, share);
        int primaryWidth = Math.min(Math.min(units(170), (right() - left()) / 2),
            Math.max(share, available - tableWidth - drawerWidth - calculatorWidth));
        calculatorWidth = Math.min(calculatorWidth, available - tableWidth - drawerWidth - primaryWidth);
        var table = new ScreenRectangle(left(), footer(), tableWidth, footerHeight());
        var calculator = calculatorWidth == 0 ? null : new ScreenRectangle(table.right() + gap, footer(), calculatorWidth, footerHeight());
        var primary = new ScreenRectangle(right() - primaryWidth, footer(), primaryWidth, footerHeight());
        int from = calculator == null ? table.right() : calculator.right();
        var drawer = drawerWidth == 0 ? null : new ScreenRectangle((from + primary.left() - drawerWidth) / 2, footer(), drawerWidth, footerHeight());
        return new Footer(table, calculator, drawer, primary);
    }

    /**
     * The panel behind everything above, drawn before the widgets. The point changes instead lie over the table, which
     * a light shade sets back, so each plaque stands at its player's seat.
     */
    void paint(GuiGraphicsExtractor graphics, TableResults.Page page) {
        if (page == TableResults.Page.POINTS) {
            graphics.fill(0, 0, width, height, 0x50000000);
            return;
        }
        graphics.pose().pushMatrix();
        graphics.pose().scale(scale, scale);
        int margin = MahjongUi.PANEL_MARGIN;
        MahjongUi.panel(graphics, margin, margin, (int) (width / scale) - 2 * margin, (int) (height / scale) - 2 * margin);
        graphics.pose().popMatrix();
    }
}
