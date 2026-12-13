package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Packs compact check items left to right in order into lines of a fixed width, with eight pixels between items on
 * the same line. An item may carry a square help button two pixels after it; the help button is counted in the item's
 * width so both wrap together. An item that does not fit on the current line wraps to the next line; an item wider
 * than the line takes a line of its own with its check button clamped so its label truncates while any help button
 * stays inside the line. The layout depends only on the item labels, which items carry help buttons, and the available
 * width, never on the items' values.
 */
record CheckFlow(List<Placement> items, int lines) {
    static final int LINE_HEIGHT = 14;
    static final int GAP = 8;
    static final int HELP_GAP = 2;

    /**
     * Zero-based line index, horizontal offset from the line start, clamped check-button width, and optional help
     * button flag of one packed check item.
     */
    record Placement(int line, int x, int width, boolean help) {
        /** Horizontal offset of the item's square help button from the line start, or -1 when it has none. */
        int helpX() { return help ? x + width + HELP_GAP : -1; }
    }

    /**
     * Packs check items for {@code labels} in order inside lines of {@code maxWidth} pixels using
     * {@link MahjongButton#checkWidth(Font, Component)}. Returns an empty flow with zero lines when {@code labels} is
     * empty.
     */
    static CheckFlow layout(Font font, List<Component> labels, int maxWidth) {
        return layout(font, labels, index -> false, maxWidth);
    }

    /**
     * Packs check items for {@code labels} in order inside lines of {@code maxWidth} pixels, reserving a square help
     * button {@link #HELP_GAP} pixels after each item where {@code hasHelp} tests true for its index. Returns an empty
     * flow with zero lines when {@code labels} is empty.
     */
    static CheckFlow layout(Font font, List<Component> labels, IntPredicate hasHelp, int maxWidth) {
        if (labels.isEmpty()) return new CheckFlow(List.of(), 0);
        int limit = Math.max(1, maxWidth);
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
