package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;

/** Visible Chinese-table discards keep their history indices when calls leave gaps. */
final class ChineseRiverLayout {
    static final int COLUMNS = 6;

    record Part(int tile, int historyIndex, int gridIndex) {
        int column() { return ChineseRiverLayout.column(gridIndex); }
        int row() { return ChineseRiverLayout.row(gridIndex); }
    }

    private ChineseRiverLayout() {}

    static int column(int index) { return index % COLUMNS; }
    static int row(int index) { return index / COLUMNS; }

    static List<Part> of(List<TableBoardState.Discard> river) {
        var parts = new ArrayList<Part>();
        for (int history = 0; history < river.size(); history++) {
            var discard = river.get(history);
            if (!discard.called()) parts.add(new Part(discard.tile(), history, parts.size()));
        }
        return List.copyOf(parts);
    }
}
