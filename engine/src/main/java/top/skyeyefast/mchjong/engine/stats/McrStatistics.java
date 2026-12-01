package top.skyeyefast.mchjong.engine.stats;

import java.util.Locale;
import java.util.Map;
import top.skyeyefast.mchjong.engine.McrAction;
import top.skyeyefast.mchjong.engine.McrReplay;
import top.skyeyefast.mchjong.engine.McrReplayHand;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.stats.MatchSummary.BestWin;

public final class McrStatistics extends MatchSummary.Totals {
    private McrStatistics(int seat) {
        super(seat);
        readyAtDraw = -1;
    }

    public static MatchSummary summarize(ReplayMatch match, int seat) {
        var totals = new McrStatistics(seat);
        match.payload(McrReplay.class).hands().forEach(totals::add);
        return totals.finish(match);
    }

    private void add(McrReplayHand hand) {
        finalPoints = hand.finalPoints().get(seat);
        if (hand.opening().dealer() == seat) dealerHands++;
        if (hand.events().stream().anyMatch(event -> event.seat() == seat && switch (event.kind()) {
            case CHOW, PUNG -> true;
            case KONG -> openKong(hand, event);
            default -> false;
        })) calledHands++;
        var won = hand.win();
        if (won == null) {
            drawHands++;
        } else if (won.winner() == seat) {
            var score = won.score();
            var ids = score.fans().stream().map(fan -> fan.mixedKongPair() ? "mixed_kong_pair"
                : fan.id().toLowerCase(Locale.ROOT)).distinct().toList();
            win(won.fromSeat() < 0, new BestWin(won.deltas().get(seat), 0, 0, 0, score.totalFan(), 0, 0, ids, Map.of()));
        } else if (won.fromSeat() == seat) {
            dealIns++;
            dealInPoints -= (long) won.deltas().get(seat);
        }
    }

    private static boolean openKong(McrReplayHand hand, McrReplayHand.Event kong) {
        // A concealed kong is logged as the submitted action itself. A committed open kong
        // is logged after the response which resolves the claim window.
        var submitted = hand.decisions().get(kong.actionCursor() - 1);
        return submitted.options().get(submitted.selected()).type() != McrAction.Type.CONCEALED_KONG;
    }
}
