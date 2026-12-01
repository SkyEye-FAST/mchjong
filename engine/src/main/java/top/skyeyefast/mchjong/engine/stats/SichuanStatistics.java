package top.skyeyefast.mchjong.engine.stats;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.SichuanReplay;
import top.skyeyefast.mchjong.engine.SichuanReplayHand;
import top.skyeyefast.mchjong.engine.SichuanRules;
import top.skyeyefast.mchjong.engine.SichuanSettlement;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.stats.MatchSummary.BestWin;

public final class SichuanStatistics extends MatchSummary.Totals {
    private SichuanStatistics(int seat) { super(seat); }

    public static MatchSummary summarize(ReplayMatch match, int seat) {
        var totals = new SichuanStatistics(seat);
        var replay = match.payload(SichuanReplay.class);
        for (var hand : replay.hands()) totals.add(hand, replay.rules());
        return totals.finish(match);
    }

    private void add(SichuanReplayHand hand, SichuanRules rules) {
        finalPoints = hand.finalPoints().get(seat);
        if (hand.opening().dealer() == seat) dealerHands++;
        if (called(hand)) calledHands++;
        var result = hand.result();
        if (result.wins().isEmpty()) {
            drawHands++;
            if (result.drawStatus().get(seat) == SichuanSettlement.DrawStatus.READY) readyAtDraw++;
        }
        boolean supplied = false;
        for (var won : result.wins()) {
            if (!won.selfDraw() && won.supplier() == seat) supplied = true;
            if (won.seat() != seat) continue;
            var score = won.score();
            var ids = score.patterns().stream().map(pattern -> pattern == SichuanSettlement.Fan.ROOT && !rules.separateKongFan()
                ? "root_with_kong" : pattern.name().toLowerCase(Locale.ROOT)).distinct().toList();
            long points = result.ledger().stream().filter(entry -> entry.recipient() == seat
                && (entry.type() == SichuanSettlement.Type.SELF_DRAW_WIN || discardPayment(entry)))
                .mapToLong(SichuanSettlement.Entry::amount).sum();
            win(won.selfDraw(), new BestWin(points, 0, 0, 0, score.fan(), score.value(), 0,
                ids.isEmpty() ? List.of("basic") : ids, Map.of()));
        }
        if (supplied) {
            dealIns++;
            dealInPoints += result.ledger().stream().filter(entry -> entry.payer() == seat && discardPayment(entry))
                .mapToLong(SichuanSettlement.Entry::amount).sum();
        }
    }

    private boolean called(SichuanReplayHand hand) {
        int discarded = Tile.ABSENT;
        for (var event : hand.events()) {
            if (event.kind() == SichuanReplayHand.Kind.DISCARD) discarded = event.tile();
            // Open kongs retain the physical discarded tile as their called tile.
            if (event.seat() == seat && (event.kind() == SichuanReplayHand.Kind.PUNG
                || event.kind() == SichuanReplayHand.Kind.KONG && event.tile() == discarded)) return true;
        }
        return false;
    }

    private static boolean discardPayment(SichuanSettlement.Entry entry) {
        return entry.type() == SichuanSettlement.Type.DISCARD_WIN || entry.kongTransfer();
    }
}
