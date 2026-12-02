package top.skyeyefast.mchjong.hongkong.engine;

import java.util.Objects;
import top.skyeyefast.mchjong.engine.Tile;

/** Server-certified facts about the winning tile. */
public record HongKongWinContext(Method method, int seatWind, int prevailingWind, boolean flowers, boolean lastDraw,
                                int consecutiveKongs, Opening opening, boolean eastDeclaredConcealedKong) {
    public enum Method {
        SELF_DRAW, DISCARD, ROB_ADDED_KONG, ROB_CONCEALED_KONG;
        public boolean robbingKong() { return this == ROB_ADDED_KONG || this == ROB_CONCEALED_KONG; }
    }
    public enum Opening { NONE, INITIAL_EAST_HAND, EAST_FIRST_DISCARD }

    public HongKongWinContext {
        Objects.requireNonNull(method);
        Objects.requireNonNull(opening);
        if (seatWind < Tile.EAST || seatWind > Tile.NORTH || prevailingWind < Tile.EAST || prevailingWind > Tile.NORTH
            || consecutiveKongs < 0 || consecutiveKongs > 4 || method != Method.SELF_DRAW && (lastDraw || consecutiveKongs != 0)
            || opening == Opening.INITIAL_EAST_HAND && (method != Method.SELF_DRAW || seatWind != Tile.EAST || lastDraw)
            || opening == Opening.EAST_FIRST_DISCARD && (method != Method.DISCARD || seatWind == Tile.EAST))
            throw new IllegalArgumentException("Invalid Hong Kong win context");
    }
}
