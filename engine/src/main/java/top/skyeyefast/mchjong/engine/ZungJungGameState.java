package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.Objects;

/** A sealed opening and accepted moves rebuild the live position and its pending responses. */
public record ZungJungGameState(int format, long seed, boolean manual, List<Integer> stock, int handNumber,
                                long decision, long revision, Deal deal, List<Move> moves) {
    public static final int FORMAT = 1;
    static final int MAX_MOVES = 512;

    public ZungJungGameState {
        Objects.requireNonNull(deal);
        stock = List.copyOf(stock);
        moves = List.copyOf(moves);
        if (format != FORMAT || !ZungJungWall.validStock(stock) || handNumber < 1 || handNumber > ZungJungGame.MATCH_HANDS
            || deal.opening().dealer() != (handNumber - 1) % 4 || moves.size() > MAX_MOVES
            || deal.startingPoints().stream().anyMatch(points -> Math.abs((long) points) > 960L * (handNumber - 1))
            || decision < 1 || decision >= Long.MAX_VALUE - 2 * MAX_MOVES
            || revision < 1 || revision >= Long.MAX_VALUE - MAX_MOVES)
            throw new IllegalArgumentException("Invalid Zung Jung save position");
    }

    public record Deal(ZungJungOpening opening, List<Integer> wall, List<Integer> startingPoints) {
        public Deal {
            Objects.requireNonNull(opening);
            wall = List.copyOf(wall);
            startingPoints = List.copyOf(startingPoints);
            if (!ZungJungWall.validStock(wall) || startingPoints.size() != 4
                || startingPoints.stream().mapToLong(Integer::longValue).sum() != 0
                || startingPoints.stream().anyMatch(points -> Math.abs((long) points) > 960L * (ZungJungGame.MATCH_HANDS - 1)))
                throw new IllegalArgumentException("Invalid Zung Jung sealed deal");
        }
    }

    public record Move(int seat, ZungJungAction action) {
        public Move {
            if (seat < 0 || seat > 3) throw new IllegalArgumentException("Invalid Zung Jung acting seat");
            Objects.requireNonNull(action);
        }
    }
}
