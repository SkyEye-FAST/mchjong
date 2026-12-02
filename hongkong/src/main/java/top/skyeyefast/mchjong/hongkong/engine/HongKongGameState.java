package top.skyeyefast.mchjong.hongkong.engine;

import java.util.List;
import java.util.Objects;

/** A sealed opening and accepted moves rebuild the live position and its pending responses. */
public record HongKongGameState(int format, long seed, HongKongRules rules, boolean manual, List<Integer> stock, int handNumber,
                                long decision, long revision, Deal deal, List<Move> moves) {
    public static final int FORMAT = 1;
    static final int MAX_MOVES = 768;

    public HongKongGameState {
        Objects.requireNonNull(deal);
        Objects.requireNonNull(rules);
        stock = List.copyOf(stock);
        moves = List.copyOf(moves);
        if (format != FORMAT || !rules.accepts(stock) || !rules.accepts(deal.wall()) || handNumber < 1 || handNumber > HongKongGame.MATCH_HANDS
            || deal.opening().dealer() != (handNumber - 1) % 4 || moves.size() > MAX_MOVES
            || deal.startingPoints().stream().anyMatch(points -> Math.abs((long) points) > (long) HongKongSettlement.MAX_TRANSFER * (handNumber - 1))
            || decision < 1 || decision >= Long.MAX_VALUE - 2 * MAX_MOVES
            || revision < 1 || revision >= Long.MAX_VALUE - MAX_MOVES)
            throw new IllegalArgumentException("Invalid Hong Kong save position");
    }

    public record Deal(HongKongOpening opening, List<Integer> wall, List<Integer> startingPoints) {
        public Deal {
            Objects.requireNonNull(opening);
            wall = List.copyOf(wall);
            startingPoints = List.copyOf(startingPoints);
            if (!HongKongRules.validStock(wall) || startingPoints.size() != 4
                || startingPoints.stream().mapToLong(Integer::longValue).sum() != 0
                || startingPoints.stream().anyMatch(points -> Math.abs((long) points) > (long) HongKongSettlement.MAX_TRANSFER * (HongKongGame.MATCH_HANDS - 1)))
                throw new IllegalArgumentException("Invalid Hong Kong sealed deal");
        }
    }

    public record Move(int seat, HongKongAction action) {
        public Move {
            if (seat < 0 || seat > 3) throw new IllegalArgumentException("Invalid Hong Kong acting seat");
            Objects.requireNonNull(action);
        }
    }
}
