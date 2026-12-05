package top.skyeyefast.mchjong.client;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.RiichiView;

/** Client-side held table state and formatting for viewer-relative point differences. */
final class TablePointDisplay {
    private static BlockPos heldTable;

    private TablePointDisplay() {}

    static void hold(BlockPos table) {
        heldTable = table == null ? null : table.immutable();
    }

    static void release(BlockPos table) {
        if (table != null && table.equals(heldTable)) heldTable = null;
    }

    static boolean active(BlockPos table) {
        return table != null && table.equals(heldTable);
    }

    static boolean showDifference(TableBoardState view, int seat, boolean differences) {
        return differences && view.viewerSeat() >= 0 && view.viewerSeat() < view.seats().size() && seat != view.viewerSeat();
    }

    static boolean showDifference(RiichiView view, int seat, boolean differences) {
        return differences && view.viewerSeat() >= 0 && view.viewerSeat() < view.seats().size() && seat != view.viewerSeat();
    }

    static long displayedValue(TableBoardState view, int seat, boolean differences) {
        long points = view.seats().get(seat).points();
        return showDifference(view, seat, differences) ? points - view.seats().get(view.viewerSeat()).points() : points;
    }

    static String formatted(long value, boolean difference) {
        return difference && value > 0 ? "+" + value : Long.toString(value);
    }

    static int color(long value, boolean difference, int normalColor) {
        if (!difference || value == 0) return normalColor;
        return value > 0 ? MahjongUi.LEAD : MahjongUi.NEGATIVE;
    }

    static Component component(TableBoardState view, int seat, boolean differences) {
        return component(displayedValue(view, seat, differences), showDifference(view, seat, differences));
    }

    static Component component(RiichiView view, int seat, boolean differences) {
        boolean difference = showDifference(view, seat, differences);
        long points = view.seats().get(seat).points();
        return component(difference ? points - view.seats().get(view.viewerSeat()).points() : points, difference);
    }

    private static Component component(long value, boolean difference) {
        var text = Component.literal(formatted(value, difference));
        if (!difference || value == 0) return text;
        return text.withStyle(style -> style.withColor(net.minecraft.network.chat.TextColor.fromRgb(
            (value > 0 ? MahjongUi.LEAD : MahjongUi.NEGATIVE) & 0xffffff)));
    }
}
