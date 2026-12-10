package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.Objects;

/** The hand winner, if any. Transfers use the hand value and the seat responsible for payment. */
public record ZungJungSettlement(Win win) {
    public record Win(int winner, int fromSeat, int responsibleSeat, int tile, ZungJungWinContext context, ZungJungHandScore score) {
        public Win {
            Objects.requireNonNull(context);
            Objects.requireNonNull(score);
            if (winner < 0 || winner > 3 || fromSeat < -1 || fromSeat > 3 || fromSeat == winner
                || responsibleSeat < -1 || responsibleSeat > 3 || responsibleSeat == winner
                || fromSeat < 0 && responsibleSeat != -1
                || tile < 0 || tile >= ZungJungWallLayout.SLOTS
                || (fromSeat == -1) != (context.method() == ZungJungWinContext.Method.SELF_DRAW))
                throw new IllegalArgumentException("Invalid Zung Jung settlement");
        }
    }

    public boolean draw() { return win == null; }

    public List<Integer> deltas() {
        if (draw()) return List.of(0, 0, 0, 0);
        return winDeltas(win.winner(), win.responsibleSeat(), win.score().points());
    }

    static List<Integer> winDeltas(int winner, int responsibleSeat, int points) {
        var deltas = new Integer[4];
        for (int seat = 0; seat < 4; seat++) {
            if (seat == winner) deltas[seat] = 3 * points;
            else if (responsibleSeat < 0 || points <= 25) deltas[seat] = -points;
            else deltas[seat] = seat == responsibleSeat ? 50 - 3 * points : -25;
        }
        return List.of(deltas);
    }
}
