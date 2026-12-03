package top.skyeyefast.mchjong.client;


import java.util.List;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.*;

/** Rule adapters supply receipts; the result widget owns their common presentation. */
@VariantApi
public record TableResultState(Component heading, int viewerSeat, List<Seat> seats, List<Win> wins,
                        List<? extends Number> deltas, List<Integer> finalRanks, List<Double> finalUma,
                        List<Double> finalScores, List<Component> payments) {
    public record Seat(long points, List<Integer> hand, List<Meld> melds, boolean exposed, Component name,
                boolean occupied, boolean bot, boolean entityBot, Component status, MahjongVariant variant) {
        MeldLayout layout(Meld meld, int owner) { return MeldLayout.of(meld, owner, variant, exposed); }
    }
    public record Row(Component label, Component badge, String voice) {}
    public record Win(int seat, int tile, Component source, Component score, List<Row> rows, Component grade,
               String limitVoice, List<Integer> indicators, List<Integer> ura) {}
    Component name(int seat) { return seats.get(seat).name(); }
    static TableResultState riichi(RiichiView view) {
        var seats = java.util.stream.IntStream.range(0, view.seats().size()).mapToObj(i -> {
            var s = view.seats().get(i);
            return new Seat(s.points(), s.hand(), s.melds(), s.exposed(), RiichiTableScreen.playerName(view, i),
                s.occupied(), s.bot(), s.entityBot(), Component.translatable(view.result().equals("exhaustive")
                    ? s.exposed() ? "ui.mchjong.tenpai" : "ui.mchjong.noten" : "ui.mchjong.no_winner"), MahjongVariant.RIICHI);
        }).toList();
        var wins = view.wins().stream().map(w -> {
            var rows = ScoreAnnouncements.rows(view, w).stream().map(r -> new Row(ClientYakuSets.awardName(view.rules().yakuSelection(), r.awardId(), r.translationKey()),
                r.han() > 0 ? Component.translatable("ui.mchjong.han", r.han()) : Component.empty(), r.voice())).toList();
            String limit = ScoreAnnouncements.limit(w.score(), w.seat() == view.dealer());
            return new Win(w.seat(), w.tile(), w.from() < 0 ? Component.translatable("result.mchjong." + view.result())
                : Component.translatable("ui.mchjong.ron_from", seats.get(w.from()).name()),
                w.score().yakuman() > 0 ? Component.translatable("ui.mchjong.yakuman", w.score().yakuman())
                    : Component.translatable("ui.mchjong.han_fu", w.score().han(), w.score().fu()), rows,
                limit == null ? Component.empty() : Component.translatable(ScoreAnnouncements.SUBTITLES.get(limit)), limit,
                indicators(view, false), view.seats().get(w.seat()).riichi() ? indicators(view, true) : List.of());
        }).toList();
        return new TableResultState(Component.translatable("result.mchjong." + view.result()), view.viewerSeat(), seats,
            wins, view.deltas(), view.finalRanks(), view.finalUma(), view.finalScores(), List.of());
    }
    TableResultState withViewer(int viewer) {
        if (ClientVariantDefinitions.get(seats.getFirst().variant()).hidesOtherReplayHands()) {
            var visible = java.util.stream.IntStream.range(0, seats.size()).mapToObj(i -> {
                var p = seats.get(i);
                return new Seat(p.points(),i == viewer ? p.hand() : java.util.Collections.nCopies(p.hand().size(),Tile.HIDDEN),
                    TableBoardState.hiddenClosedMelds(p.melds(),i,viewer),i == viewer,p.name(),p.occupied(),p.bot(),p.entityBot(),p.status(),p.variant());
            }).toList();
            return new TableResultState(heading,viewer,visible,wins,deltas,finalRanks,finalUma,finalScores,payments);
        }
        return new TableResultState(heading, viewer, seats, wins, deltas, finalRanks, finalUma, finalScores, payments);
    }
    static TableResultState replay(ReplayMatch match, ReplayHand hand, int viewer) {
        var seats = java.util.stream.IntStream.range(0, hand.finalSeats().size()).mapToObj(i -> {
            var s = hand.finalSeats().get(i);
            return new Seat(s.points(), s.hand(), s.melds(), s.exposed(), RoomMembers.name(match.participants().get(i).name()),
                s.occupied(), s.bot(), s.entityBot(), Component.translatable(hand.result().equals("exhaustive")
                    ? s.exposed() ? "ui.mchjong.tenpai" : "ui.mchjong.noten" : "ui.mchjong.no_winner"), MahjongVariant.RIICHI);
        }).toList();
        var wins = hand.wins().stream().map(w -> {
            var rows = new java.util.ArrayList<Row>();
            for (var y : w.score().yaku()) rows.add(new Row(ClientYakuSets.awardName(match.payload(RiichiReplay.class).rules().yakuSelection(), y.name(), YakuCatalog.translationKey(y.name())),
                y.yakuman() ? Component.empty() : Component.translatable("ui.mchjong.han", y.han()), null));
            int bonus = w.dora() + w.ura() + w.redDora() + w.nukiDora();
            if (bonus > 0) rows.add(new Row(Component.translatable("ui.mchjong.dora", bonus), Component.empty(), null));
            String limit = ScoreAnnouncements.limit(w.score(), w.seat() == hand.dealer());
            return new Win(w.seat(), w.tile(), w.from() < 0 ? Component.translatable("result.mchjong." + hand.result())
                : Component.translatable("ui.mchjong.ron_from", seats.get(w.from()).name()),
                w.score().yakuman() > 0 ? Component.translatable("ui.mchjong.yakuman", w.score().yakuman())
                    : Component.translatable("ui.mchjong.han_fu", w.score().han(), w.score().fu()), List.copyOf(rows),
                limit == null ? Component.empty() : Component.translatable(ScoreAnnouncements.SUBTITLES.get(limit)), null,
                hand.dora(), hand.finalSeats().get(w.seat()).riichi() ? hand.ura() : List.of());
        }).toList();
        return new TableResultState(Component.translatable("result.mchjong." + hand.result()), viewer, seats, wins,
            hand.deltas(), hand.finalRanks(), List.of(), hand.finalScores(), List.of());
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
