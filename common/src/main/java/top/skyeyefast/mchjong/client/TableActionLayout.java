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
        if (immersive) {
            float scale = TableCanvas.interfaceScale(true);
            int available = canvasWidth - Math.round(8 * scale) - immersiveLeft() - Math.round(4 * scale);
            return immersive(count, canvasWidth, canvasHeight, handTop, minButtonWidth, available, scale);
        }
        int available = canvasWidth - 20 - automationWidth;
        int columns = Math.min(Math.max(1, count), Math.max(1, Math.min(3, available / 88)));
        int width = Math.min(132, (available - (columns - 1) * 4) / columns);
        int height = 26, gap = 4;
        int left = canvasWidth - 10 - columns * (width + gap) + gap;
        int span = Math.max(1, ((count + columns - 1) / columns)) * (height + gap) - gap;
        int top = (handTop < 0 ? canvasHeight - 24 : handTop - 12) - span;
        return new TableActionLayout(columns, width, height, gap, left, top, span, columns);
    }

    /** Left clearance of the foreground action row, in canvas pixels. */
    static int immersiveLeft() {
        return TableSettings.get().show(TableSettings.Information.SEAT_CARDS)
            ? TableCanvas.card(0).right() : TableCanvas.toggleColumnRight();
    }

    static TableActionLayout immersiveCalls(int count, int handTop, int foregroundLeft, int toggleRight, float scale) {
        int gap = Math.round(4 * scale), minWidth = Math.round(40 * scale);
        int available = TableCanvas.WIDTH - Math.round(8 * scale) - Math.max(foregroundLeft, toggleRight) - gap;
        // A second row gets a narrower interval: the toggles on the left, the opposing glass hand on the right.
        if (count > fittingColumns(available, minWidth, gap)) {
            int right = upperCallRight(gap);
            int left = Math.max(toggleRight + gap, TableCanvas.WIDTH - right);
            available = Math.min(available, right - left);
        }
        return immersive(count, TableCanvas.WIDTH, TableCanvas.HEIGHT, handTop, 0, available, scale);
    }

    private static TableActionLayout immersive(int count, int canvasWidth, int canvasHeight, int handTop,
                                               int minButtonWidth, int available, float scale) {
        int gap = Math.round(4 * scale), height = Math.round(18 * scale), maxWidth = Math.round(76 * scale);
        int minWidth = net.minecraft.util.Mth.clamp(Math.max(Math.round(40 * scale), minButtonWidth), 1, Math.max(1, Math.min(available, maxWidth)));
        int columns = Math.min(Math.max(1, count), fittingColumns(available, minWidth, gap));
        int width = net.minecraft.util.Mth.clamp((Math.min(canvasWidth * 3 / 5, available) - (columns - 1) * gap) / columns, minWidth, maxWidth);
        int left = canvasWidth - Math.round(8 * scale) - columns * (width + gap) + gap;
        int rows = Math.max(1, (count + columns - 1) / columns);
        int span = rows * (height + gap) - gap;
        int top = (handTop < 0 ? canvasHeight - 112 : handTop - gap) - span;
        int topCount = rows > 1 && count % columns != 0 ? count % columns : columns;
        return new TableActionLayout(columns, width, height, gap, left, top, span, topCount);
    }

    private static int fittingColumns(int available, int minWidth, int gap) {
        return Math.max(1, (available + gap) / (minWidth + gap));
    }

    /** Rows for paged calls: besides the {@code fixed} buttons of every page, the page button and one call must fit. */
    int callRowCount(boolean immersive, int fixed) {
        return Math.max(immersive ? 2 : 1, (fixed + 2 + columns - 1) / columns);
    }

    TableActionLayout callRows(int rows) {
        int span = rows * (height + gap) - gap;
        return new TableActionLayout(columns, width, height, gap, left, top + spanHeight - span, span, columns);
    }

    /** The upper rows clear the right opponent's glass tiles; the lowest one stays beside the viewer's card. */
    int callX(int slot) {
        if (y(slot) + height >= top + spanHeight) return x(slot);
        return x(slot) - Math.max(0, x(topCount - 1) + width - upperCallRight(gap));
    }

    private static int upperCallRight(int gap) {
        double rail = TableImmersiveTable.outerRail(1)
            - TableImmersiveTable.dimensions(MahjongVariant.RIICHI).height() * TableImmersiveTable.WORLD_SCALE / 2;
        return (int) TableProjection.project(rail, 0, 0).x() - gap;
    }
    int x(int slot) { return left + column(slot) * (width + gap); }
    int y(int slot) { return top + row(slot) * (height + gap); }
    private int column(int slot) { return slot < topCount ? slot : (slot - topCount) % columns; }
    private int row(int slot) { return slot < topCount ? 0 : 1 + (slot - topCount) / columns; }
}
