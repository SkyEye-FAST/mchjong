package top.skyeyefast.mchjong.engine.stats;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.YakuSet;
import top.skyeyefast.mchjong.engine.stats.MatchSummary.BestWin;

public record PlayerStatistics(int matches, int completeMatches, List<Integer> placementCounts, double averagePlacement,
                               double firstPlaceRate, double averageFinalScore, long hands, double winRate, double dealInRate,
                               double selfDrawShare, double riichiRate, double callRate, double averageWinPoints,
                               double averageDealInPoints, double readyAtDrawRate, List<PatternCount> topPatterns,
                               BestWin bestWin, List<Placement> placements) {
    public enum Window { ALL, RECENT }
    public record PatternCount(String id, int count, YakuSet.Text customName) {}
    public record Placement(int rank, int players, long updatedAt) {}
    private static final Comparator<MatchSummary> NEWEST_FIRST = Comparator.comparingLong(MatchSummary::updatedAt)
        .thenComparing(MatchSummary::matchId).reversed();

    public PlayerStatistics {
        placementCounts = List.copyOf(placementCounts);
        topPatterns = List.copyOf(topPatterns);
        placements = List.copyOf(placements);
    }

    public static PlayerStatistics of(List<MatchSummary> history, MahjongVariant variant, int players, Window window) {
        var matches = history.stream().filter(match -> match.variant() == variant && match.players() == players)
            .sorted(NEWEST_FIRST).limit(window == Window.RECENT ? 100 : Long.MAX_VALUE).toList();
        int[] ranks = new int[players];
        int complete = 0;
        long rankTotal = 0;
        double scoreTotal = 0;
        long hands = 0, wins = 0, dealIns = 0, selfDraws = 0, calls = 0, riichi = 0;
        long winPoints = 0, dealInPoints = 0, ready = 0, draws = 0;
        BestWin best = null;
        var patterns = new HashMap<String, Integer>();
        var customNames = new HashMap<String, YakuSet.Text>();
        var placements = new ArrayList<Placement>();
        for (var match : matches) {
            if (match.complete()) {
                complete++;
                ranks[match.rank() - 1]++;
                rankTotal += match.rank();
                scoreTotal += match.finalScore();
                if (placements.size() < 50) placements.add(new Placement(match.rank(), players, match.updatedAt()));
            }
            hands += match.hands();
            wins += match.wins();
            dealIns += match.dealIns();
            selfDraws += match.selfDrawWins();
            calls += match.calledHands();
            riichi += match.riichiHands();
            winPoints += match.winPoints();
            dealInPoints += match.dealInPoints();
            if (match.readyAtDraw() >= 0) {
                ready += match.readyAtDraw();
                draws += match.drawHands();
            }
            if (match.bestWin() != null && (best == null || match.bestWin().points() > best.points())) best = match.bestWin();
            match.patterns().forEach((id, count) -> patterns.merge(id, count, Integer::sum));
            match.customPatternNames().forEach(customNames::putIfAbsent);
        }
        var top = patterns.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
            .thenComparing(Map.Entry.comparingByKey())).limit(8)
            .map(entry -> new PatternCount(entry.getKey(), entry.getValue(), customNames.get(entry.getKey()))).toList();
        java.util.Collections.reverse(placements);
        return new PlayerStatistics(matches.size(), complete, java.util.Arrays.stream(ranks).boxed().toList(),
            ratio(rankTotal, complete), ratio(ranks[0], complete), ratio(scoreTotal, complete), hands, ratio(wins, hands),
            ratio(dealIns, hands), ratio(selfDraws, wins), ratio(riichi, hands), ratio(calls, hands),
            ratio(winPoints, wins), ratio(dealInPoints, dealIns), draws == 0 ? Double.NaN : ratio(ready, draws),
            top, best, placements);
    }

    private static double ratio(double total, long count) { return count == 0 ? 0 : total / count; }
}
