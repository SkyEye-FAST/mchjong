package top.skyeyefast.mchjong.engine.stats;

import java.util.Map;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.ZungJungHandScore;
import top.skyeyefast.mchjong.engine.ZungJungReplay;
import top.skyeyefast.mchjong.engine.ZungJungReplayHand;
import top.skyeyefast.mchjong.engine.stats.MatchSummary.BestWin;

public final class ZungJungStatistics extends MatchSummary.Totals {
    private ZungJungStatistics(int seat) {
        super(seat);
        readyAtDraw = -1;
    }

    public static MatchSummary summarize(ReplayMatch match, int seat) {
        var totals = new ZungJungStatistics(seat);
        match.payload(ZungJungReplay.class).hands().forEach(totals::add);
        return totals.finish(match);
    }

    private void add(ZungJungReplayHand hand) {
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
            var ids = win.score().awards().stream().map(ZungJungHandScore.Award::id).toList();
            win(win.fromSeat() < 0, new BestWin(3L * win.score().points(), 0, 0, 0, 0, win.score().points(), 0, ids, Map.of()));
        } else if (win.fromSeat() == seat) {
            dealIns++;
            dealInPoints -= hand.result().deltas().get(seat);
        }
    }
}
