package top.skyeyefast.mchjong.engine.stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.*;

/** A player's settled hands in one match, including snapshots of unfinished matches. */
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
        if (players != 4 && (variant != MahjongVariant.RIICHI || players != 3) || seat < 0 || seat >= players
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
            if (participant.id().equals(player)) return participant.bot() ? null : new Totals(seat).summarize(match);
            seat++;
        }
        return null;
    }

    private static final class Totals {
        private final int seat;
        private int dealerHands, wins, selfDrawWins, dealIns, calledHands, drawHands, readyAtDraw;
        private int riichiHands, doubleRiichiHands, riichiWins, openWins, closedWins;
        private long finalPoints, winPoints, dealInPoints;
        private BestWin bestWin;
        private final Map<String, Integer> patterns = new HashMap<>();
        private final Map<String, YakuSet.Text> customPatternNames = new HashMap<>();

        Totals(int seat) { this.seat = seat; }

        MatchSummary summarize(ReplayMatch match) {
            switch (match.variant()) {
                case RIICHI -> match.riichi().hands().forEach(hand -> riichi(hand, match.riichi().rules()));
                case MCR -> {
                    readyAtDraw = -1;
                    match.mcr().hands().forEach(this::mcr);
                }
                case SICHUAN -> match.sichuan().hands().forEach(hand -> sichuan(hand, match.sichuan().rules()));
                case TAIWAN -> match.taiwan().hands().forEach(this::taiwan);
            }
            int rank = 0;
            double finalScore = finalPoints;
            if (match.complete()) {
                var header = match.header();
                rank = header.finalRanks().get(seat);
                finalScore = match.variant() == MahjongVariant.TAIWAN
                    ? header.taiwanScores().get(seat) : header.finalScores().get(seat);
            }
            return new MatchSummary(match.id(), match.variant(), match.participants().size(), match.startedAt(),
                match.updatedAt(), match.complete(), seat, rank, finalScore, finalPoints, match.handCount(),
                dealerHands, wins, selfDrawWins, dealIns, calledHands, drawHands, readyAtDraw, winPoints,
                dealInPoints, riichiHands, doubleRiichiHands, riichiWins, openWins, closedWins, bestWin, patterns,
                customPatternNames);
        }

        private void win(boolean selfDraw, BestWin win) {
            wins++;
            if (selfDraw) selfDrawWins++;
            winPoints += win.points();
            for (String pattern : win.patterns()) patterns.merge(pattern, 1, Integer::sum);
            customPatternNames.putAll(win.customPatternNames());
            if (bestWin == null || win.points() > bestWin.points()) bestWin = win;
        }

        private void riichi(ReplayHand hand, RiichiRules rules) {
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
                    riichiWin(player, called, false, points, score, rules.yakuSelection());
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
                riichiWin(player, called, won.from() < 0, won.deltas().get(seat), won.score(), rules.yakuSelection());
            }
            if (supplied) dealIns++;
        }

        private void riichiWin(RiichiView.Seat player, boolean called, boolean selfDraw, long points, HandScore score,
                               YakuSelection awards) {
            if (player.riichi()) riichiWins++;
            else if (called) openWins++;
            else closedWins++;
            var ids = score.yaku().stream().map(HandScore.Yaku::name).toList();
            win(selfDraw, new BestWin(points, score.han(), score.fu(), score.yakuman(), 0, 0, 0, ids, customNames(awards, ids)));
        }

        private static Map<String, YakuSet.Text> customNames(YakuSelection awards, List<String> ids) {
            var names = new HashMap<String, YakuSet.Text>();
            for (String id : ids) {
                var award = awards.find(id);
                if (award != null) names.put(id, award.name());
            }
            return names;
        }

        private void mcr(McrReplayHand hand) {
            finalPoints = hand.finalPoints().get(seat);
            if (hand.opening().dealer() == seat) dealerHands++;
            if (hand.events().stream().anyMatch(event -> event.seat() == seat && switch (event.kind()) {
                case CHOW, PUNG -> true;
                case KONG -> mcrOpenKong(hand, event);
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

        private boolean mcrOpenKong(McrReplayHand hand, McrReplayHand.Event kong) {
            // A concealed kong is logged as the submitted action itself. A committed open kong
            // is logged after the response which resolves the claim window.
            var submitted = hand.decisions().get(kong.actionCursor() - 1);
            return submitted.options().get(submitted.selected()).type() != McrAction.Type.CONCEALED_KONG;
        }

        private void sichuan(SichuanReplayHand hand, SichuanRules rules) {
            finalPoints = hand.finalPoints().get(seat);
            if (hand.opening().dealer() == seat) dealerHands++;
            if (sichuanCalled(hand)) calledHands++;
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

        private boolean sichuanCalled(SichuanReplayHand hand) {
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

        private void taiwan(TaiwanReplayHand hand) {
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
}
