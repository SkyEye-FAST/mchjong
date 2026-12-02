package top.skyeyefast.mchjong.hongkong.engine;

import top.skyeyefast.mchjong.engine.ReplayPayload;

import java.util.List;
import java.util.Objects;

/** A completed hand with its sealed physical deal, accepted moves, and verified outcome. */
public record HongKongReplayHand(int number, boolean manual, HongKongGameState.Deal deal,
                                List<HongKongGameState.Move> moves, HongKongSettlement result,
                                List<Integer> finalPoints, List<Boolean> openedHands) implements ReplayPayload.Hand {
    public HongKongReplayHand {
        Objects.requireNonNull(deal);
        Objects.requireNonNull(result);
        moves = List.copyOf(moves);
        finalPoints = List.copyOf(finalPoints);
        openedHands = List.copyOf(openedHands);
        if (number < 1 || number > HongKongGame.MATCH_HANDS || deal.opening().dealer() != (number - 1) % 4
            || moves.isEmpty() || moves.size() > HongKongGameState.MAX_MOVES
            || finalPoints.size() != 4 || openedHands.size() != 4)
            throw new IllegalArgumentException("Invalid Hong Kong replay hand");
        var deltas = result.deltas();
        for (int seat = 0; seat < 4; seat++) if (finalPoints.get(seat) != deal.startingPoints().get(seat) + deltas.get(seat))
            throw new IllegalArgumentException("Hong Kong replay points disagree with settlement");
    }
}
