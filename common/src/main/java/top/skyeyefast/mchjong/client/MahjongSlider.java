package top.skyeyefast.mchjong.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

public abstract class MahjongSlider extends AbstractSliderButton {
    private Component optionLabel;
    private Component optionValue;
    protected void option(Component label, Component value) { optionLabel = label; optionValue = value; }
    protected MahjongSlider(int x, int y, int width, int height, Component message, double value) {
        super(x, y, width, height, message, value);
    }

    @Override public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean lit = active && (isHovered() || isFocused());
        if (optionLabel == null) MahjongUi.groove(g, getX(), getY(), width, height);
        else {
            if (lit) g.fill(getX(), getY(), getX() + width, getY() + height, MahjongUi.HOVER);
            g.fill(getX() + 4, getY() + height - 1, getX() + width - 4, getY() + height, MahjongUi.INPUT);
        }
        if (active && isFocused()) g.outline(getX(), getY(), width, height, MahjongUi.BRASS);
        // A groove track with the filled part in brass and a small tile as the handle.
        int start = getX() + 6, end = getX() + width - 6;
        int handle = start + (int) Math.round(value * (end - start));
        g.fill(start, getY() + height - 5, end, getY() + height - 3, MahjongUi.INPUT);
        g.fill(start, getY() + height - 5, handle, getY() + height - 3, active ? MahjongUi.BRASS : MahjongUi.DISABLED);
        MahjongUi.tile(g, handle - 3, getY() + height - 10, 7, 9, active ? MahjongUi.Style.TILE : MahjongUi.Style.DISABLED,
            false, lit, false);
        var font = Minecraft.getInstance().font;
        int color = active ? MahjongUi.TEXT : MahjongUi.DISABLED;
        if (optionLabel == null) MahjongUi.text(g, font, getMessage(), getX() + 6, getY() + 3, width - 12, color, true);
        else {
            int valueWidth = font.width(optionValue);
            MahjongUi.text(g, font, optionLabel, getX() + 6, getY() + 2, width - valueWidth - 20, color, false);
            MahjongUi.text(g, font, optionValue, getX() + width - valueWidth - 6, getY() + 2, valueWidth, color, false);
        }
    }
}
