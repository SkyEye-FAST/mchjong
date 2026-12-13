package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntPredicate;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Lays out compact check items in reading order inside lines of a fixed width, with eight pixels between adjacent
 * items or columns. An item may carry a square help button two pixels after its label; the help button is counted in
 * the item's width so both stay together. Groups with fewer than {@link #COLUMN_THRESHOLD} items pack left to right
 * and wrap when the next item does not fit on the current line. Larger groups are aligned to equal columns that share
 * the available width, as many as leave each column wide enough for at least three quarters of the items; each item
 * starts at a column edge with its natural width, spans as many columns as it needs, and wraps to the next line when
 * too few columns remain on the current one. An item wider than the whole line has its check button clamped so its
 * label truncates while any help button stays inside the line. The layout depends only on the item labels, which
 * items carry help buttons, and the available width, never on the items' values.
 */
record CheckFlow(List<Placement> items, int lines) {
    static final int LINE_HEIGHT = 14;
    static final int GAP = 8;
    static final int HELP_GAP = 2;
    static final int COLUMN_THRESHOLD = 7;

    /**
     * Zero-based line index, horizontal offset from the line start, clamped check-button width, and optional help
     * button flag of one laid-out check item.
     */
    record Placement(int line, int x, int width, boolean help) {
        /** Horizontal offset of the item's square help button from the line start, or -1 when it has none. */
        int helpX() { return help ? x + width + HELP_GAP : -1; }
    }

    /**
     * Lays out check items for {@code labels} in order inside lines of {@code maxWidth} pixels using
     * {@link MahjongButton#checkWidth(Font, Component)}. Returns an empty layout with zero lines when {@code labels}
     * is empty.
     */
    static CheckFlow layout(Font font, List<Component> labels, int maxWidth) {
        return layout(font, labels, index -> false, maxWidth);
    }

    /**
     * Lays out check items for {@code labels} in order inside lines of {@code maxWidth} pixels, reserving a square
     * help button {@link #HELP_GAP} pixels after each item where {@code hasHelp} tests true for its index. Uses flow
     * packing below {@link #COLUMN_THRESHOLD} items and an equal-column spanning grid at or above it. Returns an empty
     * layout with zero lines when {@code labels} is empty.
     */
    static CheckFlow layout(Font font, List<Component> labels, IntPredicate hasHelp, int maxWidth) {
        if (labels.isEmpty()) return new CheckFlow(List.of(), 0);
        int limit = Math.max(1, maxWidth);
        return labels.size() < COLUMN_THRESHOLD
            ? flowLayout(font, labels, hasHelp, limit)
            : gridLayout(font, labels, hasHelp, limit);
    }

    private static CheckFlow flowLayout(Font font, List<Component> labels, IntPredicate hasHelp, int limit) {
        int helpSpan = HELP_GAP + LINE_HEIGHT;
        var placements = new ArrayList<Placement>(labels.size());
        int line = 0, x = 0;
        for (int i = 0; i < labels.size(); i++) {
            boolean help = hasHelp.test(i);
            int maxCheckWidth = help ? Math.max(1, limit - helpSpan) : limit;
            int checkWidth = Math.min(Math.max(1, MahjongButton.checkWidth(font, labels.get(i))), maxCheckWidth);
            int totalWidth = help ? checkWidth + helpSpan : checkWidth;
            int itemX = x == 0 ? 0 : x + GAP;
            if (x > 0 && itemX + totalWidth > limit) {
                line++;
                itemX = 0;
            }
            placements.add(new Placement(line, itemX, checkWidth, help));
            x = itemX + totalWidth;
        }
        return new CheckFlow(List.copyOf(placements), line + 1);
    }

    private static CheckFlow gridLayout(Font font, List<Component> labels, IntPredicate hasHelp, int limit) {
        int count = labels.size();
        int helpSpan = HELP_GAP + LINE_HEIGHT;
        boolean[] help = new boolean[count];
        int[] checkWidths = new int[count];
        int[] totalWidths = new int[count];
        for (int i = 0; i < count; i++) {
            help[i] = hasHelp.test(i);
            checkWidths[i] = Math.max(1, MahjongButton.checkWidth(font, labels.get(i)));
            totalWidths[i] = help[i] ? checkWidths[i] + helpSpan : checkWidths[i];
        }
        int[] sorted = totalWidths.clone();
        Arrays.sort(sorted);
        int targetWidth = sorted[ceilDiv(3 * count, 4) - 1];
        int columns = 1;
        for (int c = count; c > 1; c--) {
            if ((limit - (c - 1) * GAP) / c >= targetWidth) {
                columns = c;
                break;
            }
        }
        int columnWidth = (limit - (columns - 1) * GAP) / columns;
        int step = columnWidth + GAP;
        var placements = new ArrayList<Placement>(count);
        int line = 0, column = 0;
        for (int i = 0; i < count; i++) {
            int span = Math.min(columns, ceilDiv(totalWidths[i] + GAP, step));
            if (column > 0 && column + span > columns) {
                line++;
                column = 0;
            }
            int maxCheckWidth = help[i] ? Math.max(1, limit - helpSpan) : limit;
            int checkWidth = Math.min(checkWidths[i], maxCheckWidth);
            placements.add(new Placement(line, column * step, checkWidth, help[i]));
            column += span;
        }
        return new CheckFlow(List.copyOf(placements), line + 1);
    }

    private static int ceilDiv(int value, int divisor) {
        return (value + divisor - 1) / divisor;
    }

    /**
     * Creates a square help tile as tall as a check line with the caption {@code ?}, narrating the full explanation
     * name for {@code label} and using that name as its automatic tooltip.
     */
    static MahjongButton helpButton(int x, int y, Component label, Button.OnPress action) {
        return new MahjongButton(x, y, LINE_HEIGHT, LINE_HEIGHT,
            Component.translatable("rules.mchjong.explanation", label), action)
            .shortCaption(Component.literal("?"));
    }
}
