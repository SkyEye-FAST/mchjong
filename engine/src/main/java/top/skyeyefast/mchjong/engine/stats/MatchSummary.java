package top.skyeyefast.mchjong.engine.stats;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.YakuSelection;
import top.skyeyefast.mchjong.engine.YakuSet;

/** A player's settled hands in one match, including snapshots of unfinished matches. */
@VariantApi
public record MatchSummary(UUID matchId, MahjongVariant variant, int players, long startedAt, long updatedAt,
                           boolean complete, int seat, int rank, double finalScore, long finalPoints,
                           int hands, int dealerHands, int wins, int selfDrawWins, int dealIns,
                           int calledHands, int drawHands, int readyAtDraw, long winPoints, long dealInPoints,
                           int riichiHands, int doubleRiichiHands, int riichiWins, int openWins, int closedWins,
                           BestWin bestWin, Map<String, Integer> patterns, Map<String, YakuSet.Text> customPatternNames) {
    public record BestWin(long points, int han, int fu, int yakuman, int fan, int fanValue, int tai, List<String> patterns,
                          Map<String, YakuSet.Text> customPatternNames) {
        public BestWin {
            patterns = List.copyOf(patterns);
            customPatternNames = Map.copyOf(customPatternNames);
        }
    }

    public MatchSummary {
        Objects.requireNonNull(matchId);
        Objects.requireNonNull(variant);
        if (!VariantDefinitions.supportsSeatCount(variant, players) || seat < 0 || seat >= players
            || (complete ? rank < 1 || rank > players : rank != 0) || startedAt <= 0 || updatedAt < startedAt
            || !Double.isFinite(finalScore) || hands < 0 || drawHands < 0 || drawHands > hands
            || readyAtDraw < -1 || readyAtDraw > drawHands)
            throw new IllegalArgumentException("Invalid match summary");
        patterns = Map.copyOf(patterns);
        customPatternNames = Map.copyOf(customPatternNames);
    }

    public static MatchSummary of(ReplayMatch match, UUID player) {
        int seat = 0;
        for (var participant : match.participants()) {
            if (participant.id().equals(player)) return participant.bot() ? null : VariantDefinitions.summarize(match, seat);
            seat++;
        }
        return null;
    }

    public static class Totals {
        protected final int seat;
        protected int dealerHands, dealIns, calledHands, drawHands, readyAtDraw;
        int riichiHands, doubleRiichiHands, riichiWins;
        protected int openWins, closedWins;
        protected long finalPoints, dealInPoints;
        private int wins, selfDrawWins;
        private long winPoints;
        private BestWin bestWin;
        private final Map<String, Integer> patterns = new HashMap<>();
        private final Map<String, YakuSet.Text> customPatternNames = new HashMap<>();

        protected Totals(int seat) { this.seat = seat; }

        protected final MatchSummary finish(ReplayMatch match) {
            int rank = 0;
            double finalScore = finalPoints;
            if (match.complete()) {
                var header = match.header();
                rank = header.finalRanks().get(seat);
                finalScore = header.score(seat).doubleValue();
            }
            return new MatchSummary(match.id(), match.variant(), match.participants().size(), match.startedAt(),
                match.updatedAt(), match.complete(), seat, rank, finalScore, finalPoints, match.handCount(),
                dealerHands, wins, selfDrawWins, dealIns, calledHands, drawHands, readyAtDraw, winPoints,
                dealInPoints, riichiHands, doubleRiichiHands, riichiWins, openWins, closedWins, bestWin, patterns,
                customPatternNames);
        }

        protected final void win(boolean selfDraw, BestWin win) {
            wins++;
            if (selfDraw) selfDrawWins++;
            winPoints += win.points();
            for (String pattern : win.patterns()) patterns.merge(pattern, 1, Integer::sum);
            customPatternNames.putAll(win.customPatternNames());
            if (bestWin == null || win.points() > bestWin.points()) bestWin = win;
        }

        static Map<String, YakuSet.Text> customNames(YakuSelection awards, List<String> ids) {
            var names = new HashMap<String, YakuSet.Text>();
            for (String id : ids) {
                var award = awards.find(id);
                if (award != null) names.put(id, award.name());
            }
            return names;
        }
    }
}
