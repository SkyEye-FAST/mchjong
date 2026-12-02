package top.skyeyefast.mchjong.hongkong.engine;

import java.util.ArrayList;
import java.util.List;
import top.skyeyefast.mchjong.engine.WallLayout;

/** Fixed slots run left to right per seat. Wall draws go clockwise, opposite to turns. */
public final class HongKongWallLayout {
    static final int DEALT_TILES = 53;

    public enum Layer { UPPER, LOWER }
    public record Take(int seat, int slot) {}

    private HongKongWallLayout() {}

    public static int stacks(int size) {
        if (size != 136 && size != 144) throw new IllegalArgumentException("Invalid Hong Kong wall size");
        return size / 8;
    }

    public static int slot(int size, int seat, int column, Layer layer) {
        if (seat < 0 || seat >= 4 || column < 0 || column >= stacks(size))
            throw new IllegalArgumentException("Invalid Hong Kong wall position");
        return 2 * (seat * stacks(size) + column) + layer.ordinal();
    }

    public static int side(int size, int slot) { checkSlot(size, slot); return slot / (2 * stacks(size)); }
    public static int column(int size, int slot) { checkSlot(size, slot); return slot / 2 % stacks(size); }
    public static Layer layer(int slot) { return slot % 2 == 0 ? Layer.UPPER : Layer.LOWER; }

    public static int drawSlot(int size, HongKongOpening opening, int offset) {
        checkSlot(size, offset);
        return 2 * WallLayout.stack(offset, opening.breakOffset(size), size) + offset % 2;
    }

    /** The tail proceeds in reverse stack order, upper tile first. */
    public static int replacementSlot(int size, HongKongOpening opening, int offset) {
        checkSlot(size, offset);
        return drawSlot(size, opening, size - 2 - 2 * (offset / 2) + offset % 2);
    }

    static int packetSize(int packet) { return packet < 12 ? 4 : packet == 12 ? 2 : 1; }
    static int packetOffset(int packet) { return packet < 13 ? packet * 4 : 50 + packet - 13; }

    public static List<Take> initialDeal(int size, HongKongOpening opening) {
        var result = new ArrayList<Take>(DEALT_TILES);
        int dealer = opening.dealer();
        for (int offset = 0; offset < 48; offset++)
            result.add(new Take((dealer + offset / 4) % 4, drawSlot(size, opening, offset)));
        result.add(new Take(dealer, drawSlot(size, opening, 48)));
        result.add(new Take(dealer, drawSlot(size, opening, 52)));
        for (int wind = 1; wind <= 3; wind++)
            result.add(new Take((dealer + wind) % 4, drawSlot(size, opening, 48 + wind)));
        return List.copyOf(result);
    }

    private static void checkSlot(int size, int slot) {
        if (slot < 0 || slot >= 8 * stacks(size)) throw new IllegalArgumentException("Invalid Hong Kong wall slot");
    }
}
