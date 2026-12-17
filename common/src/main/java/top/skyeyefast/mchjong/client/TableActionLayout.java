package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.engine.MahjongVariant;

/** The action strip uses the same compact grid in every ruleset. */
record TableActionLayout(int columns, int width, int height, int gap, int left, int top, int spanHeight, int topCount) {
    static TableActionLayout of(int count, int canvasWidth, int canvasHeight, int handTop,
                               boolean immersive, int automationWidth) {
        return of(count, canvasWidth, canvasHeight, handTop, immersive, automationWidth, 0);
    }

    static TableActionLayout of(int count, int canvasWidth, int canvasHeight, int handTop,
                               boolean immersive, int automationWidth, int minButtonWidth) {
        int columns, width, height, gap, left, top;
        if (immersive) {
            // In interface units above the right part of the hand, clear of the viewer's seat card.
            gap = TableCanvas.units(4, true);
            int maxWidth = TableCanvas.units(76, true);
            int rightMargin = TableCanvas.units(8, true);
            int available = canvasWidth - rightMargin - (TableSettings.get().show(TableSettings.Information.SEAT_CARDS)
                ? TableCanvas.card(0).right() + gap : TableCanvas.toggleColumnRight() + gap);
            int minWidth = Math.clamp(Math.max(TableCanvas.units(40, true), minButtonWidth), 1, Math.min(available, maxWidth));
            columns = Math.min(Math.max(1, count), Math.max(1, (available + gap) / (minWidth + gap)));
            width = Math.clamp((Math.min(canvasWidth * 3 / 5, available) - (columns - 1) * gap) / columns, minWidth, maxWidth);
            height = TableCanvas.units(18, true);
            left = canvasWidth - columns * width - (columns - 1) * gap - rightMargin;
        } else {
            int available = canvasWidth - 20 - automationWidth;
            columns = Math.min(Math.max(1, count), Math.max(1, Math.min(3, available / 88)));
            width = Math.min(132, (available - (columns - 1) * 4) / columns);
            height = 26; gap = 4;
            left = canvasWidth - 10 - columns * (width + gap) + gap;
        }
        int rows = Math.max(1, (count + columns - 1) / columns);
        int span = rows * (height + gap) - gap;
        top = (handTop < 0 ? canvasHeight - (immersive ? 112 : 24) : handTop - (immersive ? TableCanvas.units(4, true) : 12)) - span;
        int topCount = immersive && rows > 1 && count % columns != 0 ? count % columns : columns;
        return new TableActionLayout(columns, width, height, gap, left, top, span, topCount);
    }
    TableActionLayout callRows(boolean immersive) {
        int span = immersive ? 2 * height + gap : height;
        return new TableActionLayout(columns, width, height, gap, left, top + spanHeight - span, span, columns);
    }

    /** The upper row clears the right opponent's glass tiles; the lower one stays beside the viewer's card. */
    int callX(int slot) {
        if (spanHeight <= height || slot >= topCount) return x(slot);
        double rail = TableImmersiveTable.outerRail(1)
            - TableImmersiveTable.dimensions(MahjongVariant.RIICHI).height() * TableImmersiveTable.WORLD_SCALE / 2;
        int right = (int) TableProjection.project(rail, 0, 0).x() - gap;
        return x(slot) - Math.max(0, x(topCount - 1) + width - right);
    }
    int x(int slot) { return left + column(slot) * (width + gap); }
    int y(int slot) { return top + row(slot) * (height + gap); }
    private int column(int slot) { return slot < topCount ? slot : (slot - topCount) % columns; }
    private int row(int slot) { return slot < topCount ? 0 : 1 + (slot - topCount) / columns; }
}
