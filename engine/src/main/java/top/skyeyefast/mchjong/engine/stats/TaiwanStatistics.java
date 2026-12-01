package top.skyeyefast.mchjong.engine.stats;

import java.util.ArrayList;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TaiwanHandAnalyzer;
import top.skyeyefast.mchjong.engine.TaiwanReplay;
import top.skyeyefast.mchjong.engine.TaiwanReplayHand;
import top.skyeyefast.mchjong.engine.TaiwanWinContext;
import top.skyeyefast.mchjong.engine.stats.MatchSummary.BestWin;

public final class TaiwanStatistics extends MatchSummary.Totals {
    private TaiwanStatistics(int seat) { super(seat); }

    public static MatchSummary summarize(ReplayMatch match, int seat) {
        var totals = new TaiwanStatistics(seat);
        match.payload(TaiwanReplay.class).hands().forEach(totals::add);
        return totals.finish(match);
    }

    private void add(TaiwanReplayHand hand) {
        finalPoints = hand.finalScores().get(seat);
        var end = hand.finalState();
        if (end.opening().dealer() == seat) dealerHands++;
        if (hand.events().stream().anyMatch(event -> event.seat() == seat && switch (event.kind()) {
            case CHOW, PONG, OPEN_KONG -> true;
            default -> false;
        })) calledHands++;
        var outcome = end.outcome();
        var result = hand.settlement();
        if (outcome.winner() == null) {
            drawHands++;
            var player = end.players().get(seat);
            if (!TaiwanHandAnalyzer.waits(player.hand(), player.melds(), seat).isEmpty()) readyAtDraw++;
        } else if (outcome.winner() == seat) {
            var ids = new ArrayList<String>();
            var score = result.score();
            var flower = result.flowerScore();
            if (score != null) for (var award : score.awards()) ids.add(award.id());
            if (flower != null) ids.add(flower.award().id());
            int tai = flower != null ? flower.tai() : score == null ? 0 : score.tai();
            var patterns = ids.stream().distinct().toList();
            win(outcome.method() == TaiwanWinContext.Method.SELF_DRAW, new BestWin(result.deltas().get(seat),
                0, 0, 0, 0, 0, tai, patterns, customNames(end.rules().yakuSelection(), patterns)));
        } else if (outcome.supplier() != null && outcome.supplier() == seat
            && outcome.method() != TaiwanWinContext.Method.SELF_DRAW) {
            dealIns++;
            dealInPoints -= result.deltas().get(seat);
        }
    }
}
