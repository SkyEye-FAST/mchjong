package top.skyeyefast.mchjong.client;


import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.text.RoundCaptions;

/** Presentation primitives copied from an already authorized live view or replay frame. */
@VariantApi
public record TableBoardState(int viewerSeat, int players, int dealer, int round, int honba, int riichiSticks,
                       int turn, int remaining, List<Seat> seats, Focus focus,
                       boolean markTedashi, boolean dimTsumogiri, boolean layHandsOpen, Component roundLabel, Indicator indicator,
                       Map<Integer, ResourceLocation> riichiDeposits) {
    public TableBoardState(int viewerSeat, int players, int dealer, int round, int honba, int riichiSticks,
                           int turn, int remaining, List<Seat> seats, Focus focus, boolean markTedashi,
                           boolean dimTsumogiri, boolean layHandsOpen, Component roundLabel, Indicator indicator) {
        this(viewerSeat, players, dealer, round, honba, riichiSticks, turn, remaining, seats, focus,
            markTedashi, dimTsumogiri, layHandsOpen, roundLabel, indicator, Map.of());
    }

    public record Discard(int tile, boolean called, boolean riichi, boolean tsumogiri) {}
    public record Focus(int tile) {}
    public record Indicator(Component title, List<Component> seats) {
        public Indicator { seats = List.copyOf(seats); }
    }
    public static Component wind(int wind) {
        return RoundCaptions.shortWind(wind);
    }
    public record Seat(long points, List<Integer> hand, int drawn, List<Meld> melds,
                List<Discard> river, List<Integer> norths, boolean exposed, MahjongVariant variant,
                List<MeldLayout> customMelds, List<MeldLayout> boardMelds, int handSize) {
        public Seat(long points, List<Integer> hand, int drawn, List<Meld> melds,
                    List<Discard> river, List<Integer> norths, boolean exposed, MahjongVariant variant) {
            this(points, hand, drawn, melds, river, norths, exposed, variant, null, null, 0);
        }
        MeldLayout layout(Meld meld, int owner) { return MeldLayout.of(meld, owner, variant, exposed); }
        MeldLayout layout(Meld meld, int owner, int viewer, int players) {
            return MeldLayout.onBoard(meld, owner, viewer, players, variant, exposed);
        }
        /** Free play lays out its own groups of tiles; other variants leave {@code customMelds} null. */
        boolean customLayout() { return customMelds != null; }
        int concealedHandSize() {
            return handSize > 0 ? handSize : ClientVariantDefinitions.get(variant).concealedHandSize();
        }
        List<MeldLayout> meldLayouts(int owner) {
            return customMelds == null ? melds.stream().map(meld -> layout(meld, owner)).toList() : customMelds;
        }
        List<MeldLayout> meldLayouts(int owner, int viewer, int players) {
            if (boardMelds != null) return boardMelds;
            return customMelds == null ? melds.stream().map(meld -> layout(meld, owner, viewer, players)).toList() : customMelds;
        }
        public Seat {
            hand = List.copyOf(hand);
            melds = List.copyOf(melds);
            river = List.copyOf(river);
            norths = List.copyOf(norths);
            if (customMelds != null) customMelds = List.copyOf(customMelds);
            if (boardMelds != null) boardMelds = List.copyOf(boardMelds);
        }
    }
    public TableBoardState {
        seats = List.copyOf(seats);
        riichiDeposits = Map.copyOf(riichiDeposits);
        if (players < 3 || players > 4 || seats.size() != players) throw new IllegalArgumentException("Invalid table presentation");
        if (viewerSeat < -1 || viewerSeat >= players || dealer < 0 || dealer >= players
            || riichiDeposits.keySet().stream().anyMatch(seat -> seat < 0 || seat >= players))
            throw new IllegalArgumentException("Invalid table seat");
    }
    static Seat seat(RiichiView.Seat seat) {
        return new Seat(seat.points(), seat.hand(), seat.drawn(), seat.melds(), seat.river().stream()
            .map(d -> new Discard(d.tile(), d.called(), d.riichi(), d.tsumogiri())).toList(), seat.norths(), seat.exposed(), MahjongVariant.RIICHI);
    }
    private static Component round(int round, int players) {
        return Component.translatable("ui.mchjong.round.short", Component.translatable("wind.mchjong."
            + new String[]{"east", "south", "west", "north"}[Math.min(3, round / players)]), round % players + 1);
    }
    static TableBoardState live(RiichiView view) {
        return new TableBoardState(view.viewerSeat(), view.rules().players(), view.dealer(), view.round(), view.honba(),
            view.riichiSticks(), view.turn(), view.remaining(), view.seats().stream().map(TableBoardState::seat).toList(),
            view.focus() == null ? null : new Focus(view.focus().tile()), false, false, view.openHands() && !view.exhaustiveDraw(),
            round(view.round(), view.rules().players()), null, RiichiDeposits.live(view));
    }
    public TableBoardState replay(int viewer) {
        var definition = ClientVariantDefinitions.get(seats.getFirst().variant());
        boolean marked = definition.recordsDrawnDiscards();
        if (definition.hidesOtherReplayHands()) {
            var visible = java.util.stream.IntStream.range(0, players).mapToObj(i -> {
                var p = seats.get(i);
                return new Seat(p.points(), i == viewer ? p.hand() : java.util.Collections.nCopies(p.hand().size(), Tile.HIDDEN),
                    i == viewer ? p.drawn() : Tile.ABSENT, hiddenClosedMelds(p.melds(), i, viewer), p.river(), p.norths(), false, p.variant());
            }).toList();
            return new TableBoardState(viewer,players,dealer,round,honba,riichiSticks,turn,remaining,visible,focus,
                marked,true,false,roundLabel,indicator,riichiDeposits);
        }
        return new TableBoardState(viewer, players, dealer, round, honba, riichiSticks, turn, remaining, seats, focus,
            marked, true, true, roundLabel, indicator, riichiDeposits);
    }
    static List<Meld> hiddenClosedMelds(List<Meld> melds, int owner, int viewer) {
        return melds.stream().map(m -> m.closed() && owner != viewer
            ? new Meld(m.type(),java.util.Collections.nCopies(4,Tile.HIDDEN),owner,Tile.ABSENT) : m).toList();
    }
    static TableBoardState replay(ReplayMatch match, ReplayHand hand, ReplayPlayback.Frame frame, int viewerSeat) {
        var event = frame.event();
        int sticks = hand.sticks() + (int) hand.events().stream().limit(frame.rawCursor())
            .filter(e -> e.kind() == ReplayHand.Kind.RIICHI).count();
        return new TableBoardState(viewerSeat, match.payload(RiichiReplay.class).rules().players(), hand.dealer(), hand.round(), hand.honba(), sticks,
            event != null ? event.seat() : -1, -1, frame.seats().stream().map(TableBoardState::seat).toList(),
            event != null && event.tile() >= 0 ? new Focus(event.tile()) : null, true, true, true,
            round(hand.round(), match.payload(RiichiReplay.class).rules().players()), null,
            RiichiDeposits.replay(frame.seats(), sticks, frame.settled()));
    }
}
