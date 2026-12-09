package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.TenpaiHints;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.TileFacePreset;

/** Native focus target for an on-demand wait display above the private hand. */
final class RiichiHints extends TableHintsButton {
    private final TenpaiHints hints = new TenpaiHints();
    private List<TenpaiHints.Wait> waits = List.of();
    private List<TenpaiHints.Wait> narrated = List.of();
    private Layout popup;
    private Component heading = Component.empty();

    RiichiHints() {
        super();
    }

    void clear() { waits = List.of(); visible = active = false; }

    void update(RiichiView view, int screenWidth, int buttonTop,
                int leftBound, int rightBound, int bottom, int topBound, float scale) {
        this.scale = scale;
        waits = hints.waits(view);
        popup = layout(rightBound, leftBound, topBound, bottom, waits.size(), scale);
        visible = active = !waits.isEmpty() && popup != null;
        if (!visible) setFocused(false);
        setWidth(Math.round(20 * scale));
        setHeight(Math.round(16 * scale));
        setX(screenWidth - Math.round(30 * scale));
        setY(buttonTop);
        if (visible && narrated != waits) {
            narrated = waits;
            int total = waits.stream().mapToInt(TenpaiHints.Wait::remaining).sum();
            heading = Component.translatable("hints.mchjong.waits", total);
            Component message = Component.translatable("hints.mchjong.button").append("\n").append(heading);
            for (var wait : waits) message = message.copy().append("\n")
                .append(Component.translatable("tile.mchjong." + Tile.notation(wait.kind())))
                .append(" × " + wait.remaining());
            setMessage(message);
            setTooltip(null);
        }
    }

    /** The pop-up in canvas pixels, with its size, tile step and tile width also in interface units. */
    record Layout(int x, int y, int width, int height, int unitWidth, int unitHeight, int step, int tileWidth, int columns) {}

    net.minecraft.client.gui.navigation.ScreenRectangle popupBounds() {
        return visible && (isHovered() || isFocused()) && popup != null
            ? new net.minecraft.client.gui.navigation.ScreenRectangle(popup.x(), popup.y(), popup.width(), popup.height()) : null;
    }

    static Layout layout(int rightBound, int leftBound, int topBound, int bottom, int count, float scale) {
        if (count == 0) return null;
        int available = (int) ((rightBound - leftBound) / scale);
        int columns = Math.min(count, (available - 12) / 12);
        if (columns < 1) return null;
        int rows = (count + columns - 1) / columns;
        int step = Math.min(20, (available - 12) / columns);
        int tileWidth = Math.min(step - 4, (int) ((((int) ((bottom - topBound) / scale) - 20) / rows - 12) * TileDimensions.LARGE.width() / TileDimensions.LARGE.height()));
        if (tileWidth < 5) return null;
        int height = rows * (Math.round(tileWidth * TileDimensions.LARGE.height() / TileDimensions.LARGE.width()) + 12) + 20;
        int span = Math.max(Math.min(112, available), columns * step + 12);
        int width = Math.round(span * scale);
        return new Layout(leftBound + (rightBound - leftBound - width) / 2, bottom - Math.round(height * scale),
            width, Math.round(height * scale), span, height, step, tileWidth, columns);
    }

    void renderPopup(GuiGraphicsExtractor graphics, Font font, TileFacePreset preset) {
        if (!visible || !(isHovered() || isFocused())) return;
        var box = popup;
        graphics.pose().pushMatrix();
        graphics.pose().translate(box.x(), box.y());
        graphics.pose().scale(scale, scale);
        MahjongUi.groove(graphics, 0, 0, box.unitWidth(), box.unitHeight());
        MahjongUi.text(graphics, font, heading, 6, 5, box.unitWidth() - 12, MahjongUi.ACCENT, false);
        int tileWidth = box.tileWidth();
        int tileHeight = Math.round(tileWidth * TileDimensions.LARGE.height() / TileDimensions.LARGE.width());
        for (int index = 0; index < waits.size(); index++) {
            var wait = waits.get(index);
            int x = 6 + index % box.columns() * box.step();
            int y = 17 + index / box.columns() * (tileHeight + 12);
            TileGui.tile(graphics, wait.kind() * 4, x, y, tileWidth, false, false, false, preset);
            graphics.centeredText(font, Integer.toString(wait.remaining()), x + tileWidth / 2,
                y + 3 + tileHeight, wait.remaining() == 0 ? MahjongUi.NEGATIVE : MahjongUi.TEXT);
        }
        graphics.pose().popMatrix();
    }
}
