package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/**
 * Packs compact check items left to right in order into lines of a fixed width, with eight pixels between items on
 * the same line. An item that does not fit on the current line wraps to the next line; an item wider than the line
 * takes a line of its own with its width clamped to the line width so its button truncates the label. The layout
 * depends only on the item labels and the available width, never on the items' values.
 */
record CheckFlow(List<Placement> items, int lines) {
    static final int GAP = 8;

    /** Zero-based line index, horizontal offset from the line start, and clamped width of one packed check item. */
    record Placement(int line, int x, int width) {}

    /**
     * Packs check items for {@code labels} in order inside lines of {@code maxWidth} pixels using
     * {@link MahjongButton#checkWidth(Font, Component)}. Returns an empty flow with zero lines when {@code labels} is
     * empty.
     */
    static CheckFlow layout(Font font, List<Component> labels, int maxWidth) {
        if (labels.isEmpty()) return new CheckFlow(List.of(), 0);
        int limit = Math.max(1, maxWidth);
        var placements = new ArrayList<Placement>(labels.size());
        int line = 0, x = 0;
        for (var label : labels) {
            int itemWidth = Math.min(Math.max(1, MahjongButton.checkWidth(font, label)), limit);
            int itemX = x == 0 ? 0 : x + GAP;
            if (x > 0 && itemX + itemWidth > limit) {
                line++;
                itemX = 0;
            }
            placements.add(new Placement(line, itemX, itemWidth));
            x = itemX + itemWidth;
        }
        return new CheckFlow(List.copyOf(placements), line + 1);
    }
}
