package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.VariantApi;

/** Shared floating panel, category rail, option rows and footer geometry. */
@VariantApi
public record SettingsLayout(int left, int top, int span, int rail, int height) {
    public static SettingsLayout of(int width, int height, int navigationHeight, int contentHeight) {
        int span = Math.min(464, width - 32);
        int panelHeight = Math.min(Math.min(300, height - 24), 82 + Math.max(navigationHeight, contentHeight));
        return new SettingsLayout((width - span) / 2, (height - panelHeight) / 2, span,
            navigationHeight == 0 ? 0 : Math.min(104, Math.max(76, span / 4)), panelHeight);
    }
    int bodyLeft() { return left + (rail == 0 ? 0 : rail + 8); }
    int bodyWidth() { return span - (rail == 0 ? 0 : rail + 8); }
    public int contentTop() { return top + 30; }
    int rows() { return Math.max(1, (paging() - contentTop()) / 22); }
    public int footer() { return top + height - 26; }
    public int paging() { return top + height - 52; }
    public void paint(GuiGraphicsExtractor graphics, Font font, Component title) {
        MahjongUi.panel(graphics, left - 6, top, span + 12, height);
        if (MahjongUi.big(null, font, title, 0, 0, MahjongUi.TEXT, 2, -1) <= span - 8)
            MahjongUi.big(graphics, font, title, left + 2, top + 8, MahjongUi.TEXT, 2, -1);
        else MahjongUi.text(graphics, font, title, left + 2, top + 11, span - 8, MahjongUi.TEXT, false, true);
    }
}
