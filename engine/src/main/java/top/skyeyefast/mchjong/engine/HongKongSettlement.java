package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.Objects;
import top.skyeyefast.hongkong.HongKongScoring;

/** A draw transfers nothing. The win keeps its supplier and its sole payer, when one applies. */
public record HongKongSettlement(Win win) {
    static final int MAX_TRANSFER = 768;

    public record Win(int winner, int fromSeat, int responsibleSeat, int tile, HongKongWinContext context, HongKongHandScore score) {
        public Win {
            Objects.requireNonNull(context);
            Objects.requireNonNull(score);
            if (winner < 0 || winner > 3 || fromSeat < -1 || fromSeat > 3 || fromSeat == winner
                || responsibleSeat < -1 || responsibleSeat > 3 || responsibleSeat == winner
                || (fromSeat == -1) != (context.method() == HongKongWinContext.Method.SELF_DRAW)
                || fromSeat >= 0 && responsibleSeat != fromSeat
                || context.consecutiveKongs() > 0 && responsibleSeat >= 0
                || !score.meetsMinimum()
                || (score.shape() == null ? !context.flowers() || fromSeat != -1 || !Tile.isFlower(tile) : tile < 0 || tile >= 136))
                throw new IllegalArgumentException("Invalid Hong Kong settlement");
        }
    }

    public boolean draw() { return win == null; }

    public List<Integer> deltas() {
        if (draw()) return List.of(0, 0, 0, 0);
        return winDeltas(win.winner(), win.responsibleSeat(), win.context().method(), win.score().faan());
    }

    static List<Integer> winDeltas(int winner, int responsibleSeat, HongKongWinContext.Method method, int faan) {
        var amounts = HongKongScoring.scoreAmounts(faan);
        int total = method == HongKongWinContext.Method.DISCARD ? amounts.getDiscard() : 3 * amounts.getSelfDrawEach();
        var deltas = new Integer[4];
        for (int seat = 0; seat < 4; seat++) {
            if (seat == winner) deltas[seat] = total;
            else if (responsibleSeat < 0) deltas[seat] = -amounts.getSelfDrawEach();
            else deltas[seat] = seat == responsibleSeat ? -total : 0;
        }
        return List.of(deltas);
    }
}
