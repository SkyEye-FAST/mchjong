package top.skyeyefast.mchjong.engine.stats;

import top.skyeyefast.mchjong.engine.HandScore;
import top.skyeyefast.mchjong.engine.ReplayHand;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiReplay;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RiichiSettlement;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.YakuSelection;
import top.skyeyefast.mchjong.engine.stats.MatchSummary.BestWin;

public final class RiichiStatistics extends MatchSummary.Totals {
    private RiichiStatistics(int seat) { super(seat); }

    public static MatchSummary summarize(ReplayMatch match, int seat) {
        var replay = match.payload(RiichiReplay.class);
        if (replay.rules().preset() == RiichiPreset.WASHIZU) return null;
        var totals = new RiichiStatistics(seat);
        for (var hand : replay.hands()) totals.add(hand, replay.rules());
        return totals.finish(match);
    }

    private void add(ReplayHand hand, RiichiRules rules) {
        var player = hand.finalSeats().get(seat);
        finalPoints = player.points();
        if (hand.dealer() == seat) dealerHands++;
        boolean called = player.melds().stream().anyMatch(meld -> !meld.closed());
        if (called) calledHands++;
        if (player.riichi()) {
            riichiHands++;
            if (player.doubleRiichi()) doubleRiichiHands++;
        }
        if (hand.result().equals("nagashi")) {
            // The replay records this settlement in the final rivers and the hand's net deltas.
            if (RiichiSettlement.nagashiEligible(rules, player.melds(), player.river())) {
                var score = RiichiSettlement.nagashiScore(seat == hand.dealer());
                long points = 0;
                for (int payer = 0; payer < rules.players(); payer++) if (payer != seat)
                    points += RiichiSettlement.tsumoPayment(payer, hand.dealer(), score.tsumoDealer(), score.tsumoChild());
                addWin(player, called, false, points, score, rules.yakuSelection());
            }
            return;
        }
        if (hand.wins().isEmpty()) {
            drawHands++;
            if (hand.result().equals("exhaustive") && player.exposed()) readyAtDraw++;
        }
        boolean supplied = false;
        for (var won : hand.wins()) {
            if (won.from() == seat) {
                supplied = true;
                dealInPoints -= (long) won.deltas().get(seat);
            }
            if (won.seat() != seat) continue;
            addWin(player, called, won.from() < 0, won.deltas().get(seat), won.score(), rules.yakuSelection());
        }
        if (supplied) dealIns++;
    }

    private void addWin(RiichiView.Seat player, boolean called, boolean selfDraw, long points, HandScore score,
                        YakuSelection awards) {
        if (player.riichi()) riichiWins++;
        else if (called) openWins++;
        else closedWins++;
        var ids = score.yaku().stream().map(HandScore.Yaku::name).toList();
        win(selfDraw, new BestWin(points, score.han(), score.fu(), score.yakuman(), 0, 0, 0, ids, customNames(awards, ids)));
    }
}
