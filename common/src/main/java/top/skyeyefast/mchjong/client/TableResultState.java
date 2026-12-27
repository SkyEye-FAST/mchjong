package top.skyeyefast.mchjong.client;


import java.util.List;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.text.CountedText;

/** Rule adapters supply receipts and per-seat draw waits. Draws without a ready check supply an empty outer list. */
@VariantApi
public record TableResultState(Component heading, int viewerSeat, List<Seat> seats, List<Win> wins,
                        List<List<Integer>> drawWaits,
                        List<? extends Number> deltas, List<Integer> finalRanks, List<Double> finalUma,
                        List<Double> finalScores, List<Component> payments, List<PointTransfer> transfers,
                        int dealer, int firstDealer, boolean sharedRanks, RiichiView.Washizu washizu) {
    public TableResultState(Component heading, int viewerSeat, List<Seat> seats, List<Win> wins,
                            List<List<Integer>> drawWaits,
                            List<? extends Number> deltas, List<Integer> finalRanks, List<Double> finalUma,
                            List<Double> finalScores, List<Component> payments, List<PointTransfer> transfers,
                            int dealer, int firstDealer, boolean sharedRanks) {
        this(heading, viewerSeat, seats, wins, drawWaits, deltas, finalRanks, finalUma, finalScores, payments,
            transfers, dealer, firstDealer, sharedRanks, null);
    }

    public TableResultState {
        if (!drawWaits.isEmpty() && drawWaits.size() != seats.size())
            throw new IllegalArgumentException("Draw waits must cover every seat");
        drawWaits = drawWaits.stream().map(List::copyOf).toList();
        transfers = List.copyOf(transfers);
    }
    /** Counts points in the unit of the variant, since Chinese uses a different unit for Riichi mahjong than for the others. */
    static Component points(MahjongVariant variant, long points) {
        return CountedText.of(variant == MahjongVariant.RIICHI ? "ui.mchjong.points" : "ui.mchjong.score_points", 0, points);
    }
    public record Seat(long points, List<Integer> hand, List<Meld> melds, boolean exposed, Component name,
                boolean occupied, boolean bot, boolean entityBot, Component status, MahjongVariant variant) {
        MeldLayout layout(Meld meld, int owner) { return MeldLayout.of(meld, owner, variant, exposed); }
    }
    public record Row(Component label, Component badge, String voice) {}
    public record Win(int seat, int tile, Component source, Component score, List<Row> rows, Component grade,
               String limitVoice, List<Integer> indicators, List<Integer> ura,
               Long points, List<Component> notes) {
        public Win(int seat, int tile, Component source, Component score, List<Row> rows, Component grade,
                   String limitVoice, List<Integer> indicators, List<Integer> ura) {
            this(seat, tile, source, score, rows, grade, limitVoice, indicators, ura, null, List.of());
        }
        public Win {
            notes = List.copyOf(notes);
        }
    }
    Component name(int seat) { return seats.get(seat).name(); }
    long delta(int seat) { return seat < deltas.size() ? deltas.get(seat).longValue() : 0; }
    long points(int seat, boolean before) { return seats.get(seat).points() - (before ? delta(seat) : 0); }

    int rank(int seat, boolean before) {
        if (!before && finalRanks.size() == seats.size()) return finalRanks.get(seat);
        long points = points(seat, before);
        int rank = 1;
        for (int other = 0; other < seats.size(); other++) {
            long compared = points(other, before);
            if (compared > points || compared == points && !sharedRanks
                && Math.floorMod(other - firstDealer, seats.size()) < Math.floorMod(seat - firstDealer, seats.size())) rank++;
        }
        return rank;
    }

    static List<PointTransfer> singleWinnerTransfers(int winner, List<? extends Number> deltas) {
        return java.util.stream.IntStream.range(0, deltas.size()).filter(seat -> deltas.get(seat).longValue() < 0)
            .mapToObj(seat -> new PointTransfer(seat, winner, -deltas.get(seat).longValue())).toList();
    }
    private static List<List<Integer>> riichiDrawWaits(List<Seat> seats, boolean exhaustive) {
        if (!exhaustive) return List.of();
        return seats.stream().map(seat -> RiichiDrawReveal.waits(seat.exposed(), seat.hand(), seat.melds(), seats.size() == 3)).toList();
    }

    static TableResultState riichi(RiichiView view) {
        var seats = java.util.stream.IntStream.range(0, view.seats().size()).mapToObj(i -> {
            var s = view.seats().get(i);
            return new Seat(s.points(), s.hand(), s.melds(), s.exposed(), RiichiTableScreen.playerName(view, i),
                s.occupied(), s.bot(), s.entityBot(), view.exhaustiveDraw() ? RiichiDrawReveal.status(s.exposed())
                    : Component.translatable("ui.mchjong.no_winner"), MahjongVariant.RIICHI);
        }).toList();
        var wins = new java.util.ArrayList<Win>(view.wins().size());
        boolean nagashi = view.result().equals("nagashi");
        for (int index = 0; index < view.wins().size(); index++) {
            var w = view.wins().get(index);
            var rows = riichiRows(view.rules().yakuSelection(), ScoreAnnouncements.rows(view, w));
            String limit = ScoreAnnouncements.limit(w.score(), w.seat() == view.dealer());
            long handPoints = w.score().handPoints(w.seat(), view.dealer(), view.rules().players(), w.from() < 0);
            long honbaPoints = !nagashi && index == 0 ? (long) view.honba() * 100 * (view.rules().players() - 1) : 0;
            long delta = w.seat() < view.deltas().size() ? view.deltas().get(w.seat()) : 0;
            long depositPoints = !nagashi && index == 0 ? Math.max(0, delta - handPoints - honbaPoints) : 0;
            wins.add(new Win(w.seat(), w.tile(), w.from() < 0 ? Component.translatable("result.mchjong." + view.result())
                : Component.translatable("ui.mchjong.ron_from", seats.get(w.from()).name()),
                riichiSubtotal(w.score()), rows, riichiGrade(w.score(), w.seat() == view.dealer()), limit,
                indicators(view, false), view.seats().get(w.seat()).riichi() ? indicators(view, true) : List.of(),
                handPoints, riichiNotes(honbaPoints, depositPoints)));
        }
        int firstDealer = Math.floorMod(view.dealer() - view.round(), view.rules().players());
        return new TableResultState(Component.translatable("result.mchjong." + view.result()), view.viewerSeat(), seats,
            List.copyOf(wins), riichiDrawWaits(seats, view.exhaustiveDraw()), view.deltas(), view.finalRanks(), view.finalUma(), view.finalScores(), List.of(),
            view.transfers(), view.dealer(), firstDealer, view.rules().sharedRanks(), view.washizu());
    }
    TableResultState withViewer(int viewer) {
        if (ClientVariantDefinitions.get(seats.getFirst().variant()).hidesOtherReplayHands()) {
            var visible = java.util.stream.IntStream.range(0, seats.size()).mapToObj(i -> {
                var p = seats.get(i);
                return new Seat(p.points(),i == viewer ? p.hand() : java.util.Collections.nCopies(p.hand().size(),Tile.HIDDEN),
                    TableBoardState.hiddenClosedMelds(p.melds(),i,viewer),i == viewer,p.name(),p.occupied(),p.bot(),p.entityBot(),p.status(),p.variant());
            }).toList();
            var visibleWaits = drawWaits.isEmpty() ? drawWaits : java.util.stream.IntStream.range(0, seats.size())
                .mapToObj(i -> i == viewer ? drawWaits.get(i) : List.<Integer>of()).toList();
            return new TableResultState(heading, viewer, visible, wins, visibleWaits, deltas, finalRanks, finalUma, finalScores, payments,
                transfers, dealer, firstDealer, sharedRanks, washizu);
        }
        return new TableResultState(heading, viewer, seats, wins, drawWaits, deltas, finalRanks, finalUma, finalScores, payments,
            transfers, dealer, firstDealer, sharedRanks, washizu);
    }
    static TableResultState replay(ReplayMatch match, ReplayHand hand, int viewer) {
        boolean exhaustive = hand.result().equals("exhaustive") && hand.wins().isEmpty();
        var seats = java.util.stream.IntStream.range(0, hand.finalSeats().size()).mapToObj(i -> {
            var s = hand.finalSeats().get(i);
            return new Seat(s.points(), s.hand(), s.melds(), s.exposed(), RoomMembers.name(match.participants().get(i).name()),
                s.occupied(), s.bot(), s.entityBot(), exhaustive
                    ? RiichiDrawReveal.status(s.exposed()) : Component.translatable("ui.mchjong.no_winner"), MahjongVariant.RIICHI);
        }).toList();
        int players = hand.finalSeats().size();
        var wins = hand.wins().stream().map(w -> {
            var rows = riichiRows(match.payload(RiichiReplay.class).rules().yakuSelection(), ScoreAnnouncements.rows(w.score(),
                w.dora(), w.redDora(), w.nukiDora(), w.ura(), Math.floorMod(w.seat() - hand.dealer(), players), hand.round() / players));
            long handPoints = w.score().handPoints(w.seat(), hand.dealer(), players, w.from() < 0);
            long honbaPoints = (long) w.honba() * 100 * (players - 1);
            long depositPoints = w.sticks() * 1000L;
            return new Win(w.seat(), w.tile(), w.from() < 0 ? Component.translatable("result.mchjong." + hand.result())
                : Component.translatable("ui.mchjong.ron_from", seats.get(w.from()).name()),
                riichiSubtotal(w.score()), rows, riichiGrade(w.score(), w.seat() == hand.dealer()), null,
                hand.dora(), hand.finalSeats().get(w.seat()).riichi() ? hand.ura() : List.of(),
                handPoints, riichiNotes(honbaPoints, depositPoints));
        }).toList();
        var replay = match.payload(RiichiReplay.class);
        return new TableResultState(Component.translatable("result.mchjong." + hand.result()), viewer, seats, wins, riichiDrawWaits(seats, exhaustive),
            hand.deltas(), hand.finalRanks(), List.of(), hand.finalScores(), List.of(),
            java.util.Objects.requireNonNullElse(hand.transfers(), List.of()), hand.dealer(), replay.initialDealer(), replay.rules().sharedRanks(), hand.washizu());
    }
    /** Receipt rows of a scored Riichi hand, named after the table's yaku selection. */
    static List<Row> riichiRows(YakuSelection selection, List<ScoreAnnouncements.Row> rows) {
        return rows.stream().map(r -> new Row(ClientYakuSets.awardName(selection, r.awardId(), r.translationKey()),
            r.han() > 0 ? Component.translatable("ui.mchjong.han", r.han()) : Component.empty(), r.voice())).toList();
    }

    static Component riichiSubtotal(HandScore score) {
        return score.yakuman() > 0 ? Component.empty() : Component.translatable("ui.mchjong.han_fu", score.han(), score.fu());
    }

    static Component yakumanGrade(int units) {
        return units > 6 ? Component.translatable("ui.mchjong.yakuman", units)
            : Component.translatable(units > 1 ? "score.mchjong.yakuman_" + units : "score.mchjong.yakuman");
    }

    static Component riichiGrade(HandScore score, boolean dealer) {
        if (score.yakuman() > 0) return yakumanGrade(score.yakuman());
        String limit = ScoreAnnouncements.limit(score, dealer);
        return limit == null ? Component.empty() : Component.translatable(ScoreAnnouncements.SUBTITLES.get(limit));
    }
    static List<Component> riichiNotes(long honbaPoints, long depositPoints) {
        if (honbaPoints == 0 && depositPoints == 0) return List.of();
        var notes = new java.util.ArrayList<Component>(2);
        if (honbaPoints != 0) notes.add(Component.translatable("ui.mchjong.result_honba", honbaPoints));
        if (depositPoints != 0) notes.add(Component.translatable("ui.mchjong.result_deposits", depositPoints));
        return List.copyOf(notes);
    }
    private static List<Integer> indicators(RiichiView v, boolean ura) {
        var tiles = new java.util.ArrayList<Integer>();
        for (int i = 0; i < 5; i++) { int index = v.wall().size() - (ura ? 6 : 5) - 2 * i;
            if (index >= 0 && v.wall().get(index) >= 0) tiles.add(v.wall().get(index)); }
        return List.copyOf(tiles);
    }
    public static List<Integer> ranks(List<Seat> seats) {
        return seats.stream().map(s -> 1 + (int) seats.stream().filter(other -> other.points() > s.points()).count()).toList();
    }
}
