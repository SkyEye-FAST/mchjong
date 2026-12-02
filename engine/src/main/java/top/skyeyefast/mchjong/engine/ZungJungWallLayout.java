package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;

/** Fixed wall slots in seat order. Columns run from each owner's left to right. */
public final class ZungJungWallLayout {
    public static final int STACKS_PER_SIDE = 17;
    public static final int SLOTS = 4 * STACKS_PER_SIDE * 2;
    public static final int DEAD_WALL = 14;
    public static final int PACKETS = 16;
    public static final int DEALT_TILES = 53;

    public enum Layer { UPPER, LOWER }
    public record Take(int seat, int slot) {}

    private ZungJungWallLayout() {}

    public static int slot(int seat, int column, Layer layer) {
        if (seat < 0 || seat >= 4 || column < 0 || column >= STACKS_PER_SIDE)
            throw new IllegalArgumentException("Invalid Zung Jung wall position");
        return 2 * (seat * STACKS_PER_SIDE + column) + layer.ordinal();
    }

    public static int side(int slot) { checkSlot(slot); return slot / (2 * STACKS_PER_SIDE); }
    public static int column(int slot) { checkSlot(slot); return slot / 2 % STACKS_PER_SIDE; }
    public static Layer layer(int slot) { checkSlot(slot); return slot % 2 == 0 ? Layer.UPPER : Layer.LOWER; }

    public static int drawSlot(ZungJungOpening opening, int offset) {
        checkSlot(offset);
        return 2 * WallLayout.stack(offset, opening.breakOffset(), SLOTS) + offset % 2;
    }

    /** The tail runs against the draw direction, taking the upper tile of each stack first. */
    public static int replacementSlot(ZungJungOpening opening, int offset) {
        checkSlot(offset);
        return drawSlot(opening, SLOTS - 2 - 2 * (offset / 2) + offset % 2);
    }

    public static int packetSize(int packet) { return packet < 12 ? 4 : packet == 12 ? 2 : 1; }
    static int packetOffset(int packet) { return packet < 13 ? packet * 4 : 50 + packet - 13; }

    public static List<Take> initialDeal(ZungJungOpening opening) {
        var result = new ArrayList<Take>(DEALT_TILES);
        int dealer = opening.dealer();
        for (int offset = 0; offset < 48; offset++)
            result.add(new Take((dealer + offset / 4) % 4, drawSlot(opening, offset)));
        result.add(new Take(dealer, drawSlot(opening, 48)));
        result.add(new Take(dealer, drawSlot(opening, 52)));
        for (int wind = 1; wind <= 3; wind++)
            result.add(new Take((dealer + wind) % 4, drawSlot(opening, 48 + wind)));
        return List.copyOf(result);
    }

    private static void checkSlot(int slot) {
        if (slot < 0 || slot >= SLOTS) throw new IllegalArgumentException("Invalid Zung Jung wall slot");
    }
}
