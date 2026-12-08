package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.VariantApi;

/**
 * Shared floating panel, category rail, option rows and footer geometry. {@code left} and {@code span} are the content
 * column, which the panel extends by {@link MahjongUi#INSET} on each side; {@code top} and {@code height} are the
 * panel's own, and the title and footer keep the same distance from its top and bottom edges.
 */
@VariantApi
public record SettingsLayout(int left, int top, int span, int rail, int height) {
    private static final int TITLE = 24, PAGING = 26;

    public static SettingsLayout of(int width, int height, int navigationHeight, int contentHeight) {
        int span = Math.min(464, width - 16 - 2 * MahjongUi.INSET);
        int chrome = 2 * MahjongUi.INSET + TITLE + PAGING + 20;
        int panelHeight = Math.min(Math.min(300, height - 16), chrome + Math.max(navigationHeight, contentHeight));
        return new SettingsLayout((width - span) / 2, (height - panelHeight) / 2, span,
            navigationHeight == 0 ? 0 : Math.min(104, Math.max(76, span / 4)), panelHeight);
    }
    int bodyLeft() { return left + (rail == 0 ? 0 : rail + 8); }
    int bodyWidth() { return span - (rail == 0 ? 0 : rail + 8); }
    public int contentTop() { return top + MahjongUi.INSET + TITLE; }
    int rows() { return Math.max(1, (paging() - contentTop()) / 22); }
    public int footer() { return top + height - MahjongUi.INSET - 20; }
    public int paging() { return footer() - PAGING; }
    public void paint(GuiGraphicsExtractor graphics, Font font, Component title) {
        MahjongUi.panel(graphics, left - MahjongUi.INSET, top, span + 2 * MahjongUi.INSET, height);
        int titleTop = top + MahjongUi.INSET - 2;
        if (MahjongUi.big(null, font, title, 0, 0, MahjongUi.TEXT, 2, -1) <= span)
            MahjongUi.big(graphics, font, title, left, titleTop, MahjongUi.TEXT, 2, -1);
        else MahjongUi.text(graphics, font, title, left, titleTop + 3, span, MahjongUi.TEXT, false, true);
    }
}
