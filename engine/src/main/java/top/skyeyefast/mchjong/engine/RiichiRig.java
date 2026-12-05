package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** One-shot four-player Riichi wall layouts for the built-in computer opponents. */
public enum RiichiRig {
    RIICHI_TSUMO(0, 1, 0, 0),
    RON(4, 3, 0, 2),
    PON_KAN(17, 71, 2, 2),
    YAKUMAN(7, 4, 27, 27);

    // Each dealer-relative layout keeps the other seats out of tenpai and away from calls on the target.
    private final long[] opponentSeeds;
    RiichiRig(long... opponentSeeds) { this.opponentSeeds = opponentSeeds; }

    void arrange(Wall wall, int targetOffset) {
        var stock = new ArrayList<>(wall.tiles);
        stock.sort(Tile.ORDER);
        var ordered = new ArrayList<>(Collections.nCopies(stock.size(), Tile.ABSENT));
        String hand = switch (this) {
            case RIICHI_TSUMO -> "234345m22234p5s4z";
            case RON -> "234345m234678p7z";
            case PON_KAN -> "234345m2234p9s55z";
            case YAKUMAN -> "111999m111999p1z";
        };
        int tile = 0;
        for (String group : hand.split("(?<=[mpsz])")) {
            char suit = group.charAt(group.length() - 1);
            for (int i = 0; i < group.length() - 1; i++, tile++) {
                // Three packets of four, followed by the last tile for each seat.
                int slot = tile == 12 ? 48 + targetOffset : tile / 4 * 16 + targetOffset * 4 + tile % 4;
                place(ordered, stock, slot, "" + group.charAt(i) + suit);
            }
        }
        int firstDraw = 52 + targetOffset;
        switch (this) {
            case RIICHI_TSUMO -> {
                place(ordered, stock, firstDraw, "6s");
                place(ordered, stock, firstDraw + 4, "7s");
                place(ordered, stock, wall.dora.get(0), "1m");
                place(ordered, stock, wall.ura.get(0), "1p");
            }
            case RON -> {
                place(ordered, stock, firstDraw, "4z");
                place(ordered, stock, firstDraw + 1, "7z");
            }
            case PON_KAN -> {
                place(ordered, stock, firstDraw, "4z");
                place(ordered, stock, firstDraw + 1, "5z");
                place(ordered, stock, firstDraw + 5, "5z");
                place(ordered, stock, wall.replacements.get(0), "2p");
            }
            case YAKUMAN -> {
                place(ordered, stock, firstDraw, "4z");
                place(ordered, stock, firstDraw + 4, "1z");
            }
        }
        Collections.shuffle(stock, new Random(opponentSeeds[targetOffset]));
        var remaining = stock.iterator();
        ordered.replaceAll(id -> id == Tile.ABSENT ? remaining.next() : id);
        wall.tiles = ordered;
        wall.captureInitial();
    }

    private static void place(List<Integer> ordered, List<Integer> stock, int slot, String notation) {
        int kind = Tile.parseKind(notation);
        for (int copy = 0; copy < stock.size(); copy++) {
            if (Tile.kind(stock.get(copy)) == kind) {
                ordered.set(slot, stock.remove(copy));
                return;
            }
        }
        throw new IllegalStateException("Missing tile for Riichi scenario: " + notation);
    }
}
