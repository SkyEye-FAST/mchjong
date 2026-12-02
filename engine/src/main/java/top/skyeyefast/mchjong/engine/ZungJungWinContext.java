package top.skyeyefast.mchjong.engine;

import java.util.Objects;

/** Server-certified facts about the winning tile. */
public record ZungJungWinContext(Method method, int seatWind, boolean finalDraw, boolean finalDiscard,
                                 boolean kongReplacement, Opening opening, boolean eastDeclaredConcealedKong) {
    public enum Method { SELF_DRAW, DISCARD, ROBBING_KONG }
    public enum Opening { NONE, INITIAL_EAST_HAND, EAST_FIRST_DISCARD }

    public ZungJungWinContext {
        Objects.requireNonNull(method);
        Objects.requireNonNull(opening);
        if (seatWind < Tile.EAST || seatWind > Tile.NORTH
            || method != Method.SELF_DRAW && (finalDraw || kongReplacement)
            || finalDiscard && method != Method.DISCARD
            || opening == Opening.INITIAL_EAST_HAND && (method != Method.SELF_DRAW || seatWind != Tile.EAST || finalDraw)
            || opening == Opening.EAST_FIRST_DISCARD && (method != Method.DISCARD || seatWind == Tile.EAST || finalDiscard))
            throw new IllegalArgumentException("Invalid Zung Jung win context");
    }
}
