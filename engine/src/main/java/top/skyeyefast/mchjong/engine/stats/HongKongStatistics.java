package top.skyeyefast.mchjong.engine.stats;

import java.util.Map;
import top.skyeyefast.mchjong.engine.HongKongHandScore;
import top.skyeyefast.mchjong.engine.HongKongReplay;
import top.skyeyefast.mchjong.engine.HongKongReplayHand;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.stats.MatchSummary.BestWin;

public final class HongKongStatistics extends MatchSummary.Totals {
    private HongKongStatistics(int seat) {
        super(seat);
        readyAtDraw = -1;
    }

    public static MatchSummary summarize(ReplayMatch match, int seat) {
        var totals = new HongKongStatistics(seat);
        match.payload(HongKongReplay.class).hands().forEach(totals::add);
        return totals.finish(match);
    }

    private void add(HongKongReplayHand hand) {
        finalPoints = hand.finalPoints().get(seat);
        if (hand.deal().opening().dealer() == seat) dealerHands++;
        boolean opened = hand.openedHands().get(seat);
        if (opened) calledHands++;
        var win = hand.result().win();
        if (win == null) {
            drawHands++;
        } else if (win.winner() == seat) {
            if (opened) openWins++;
            else closedWins++;
            var ids = win.score().awards().stream().map(HongKongHandScore.Award::id).toList();
            win(win.fromSeat() < 0, new BestWin(hand.result().deltas().get(seat), 0, 0, 0, win.score().faan(), 0, 0, ids, Map.of()));
        } else if (win.fromSeat() == seat) {
            dealIns++;
            dealInPoints -= hand.result().deltas().get(seat);
        }
    }
}
