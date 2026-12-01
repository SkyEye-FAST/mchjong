package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.text.CountedText;

import java.util.List;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.*;

/** Presentation primitives copied from an already authorized live view or replay frame. */
record TableBoardState(int viewerSeat, int players, int dealer, int round, int honba, int riichiSticks,
                       int turn, int remaining, List<Seat> seats, Focus focus,
                       boolean markTedashi, boolean dimTsumogiri, boolean layHandsOpen, Component roundLabel, Indicator indicator) {
    record Discard(int tile, boolean called, boolean riichi, boolean tsumogiri) {}
    record Focus(int tile) {}
    record Indicator(Component title, List<Component> seats) {
        Indicator { seats = List.copyOf(seats); }
    }
    private static Component wind(int wind) {
        return Component.translatable("wind.mchjong." + new String[]{"east", "south", "west", "north"}[wind] + ".short");
    }
    private static Component voidLabel(SichuanView.Seat seat) {
        return seat.won() ? Component.translatable("sichuan.mchjong.won").withStyle(style -> style.withColor(MahjongUi.POSITIVE))
            : seat.voidSuit() < 0 ? Component.literal("—") : Component.translatable("sichuan.mchjong.suit." + seat.voidSuit() + ".short");
    }
    record Seat(long points, List<Integer> hand, int drawn, List<Meld> melds,
                List<Discard> river, List<Integer> norths, boolean exposed, MahjongVariant variant) {
        MeldLayout layout(Meld meld, int owner) { return MeldLayout.of(meld, owner, variant, exposed); }
        Seat {
            hand = List.copyOf(hand);
            melds = List.copyOf(melds);
            river = List.copyOf(river);
            norths = List.copyOf(norths);
        }
    }
    TableBoardState {
        seats = List.copyOf(seats);
        if (players < 3 || players > 4 || seats.size() != players) throw new IllegalArgumentException("Invalid table presentation");
        if (viewerSeat < -1 || viewerSeat >= players || dealer < 0 || dealer >= players) throw new IllegalArgumentException("Invalid table seat");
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
            view.focus() == null ? null : new Focus(view.focus().tile()), false, false, view.openHands(), round(view.round(), view.rules().players()), null);
    }
    static TableBoardState live(McrView view) { return mcr(view, view.viewerSeat()); }
    static TableBoardState mcr(McrView view, int viewer) {
        var seats = view.seats().stream().map(s -> new Seat(s.points(), s.hand(), s.drawn(), s.melds(), s.river().stream()
            .map(d -> new Discard(d.tile(), d.called(), false, d.tsumogiri())).toList(), s.flowers(), view.result() != null, MahjongVariant.MCR)).toList();
        return new TableBoardState(viewer, 4, view.dealer(), view.handNumber() - 1, -1, -1, view.turn(), view.remaining(), seats,
            view.focus() == null ? null : new Focus(view.focus().tile()), false, false, view.result() != null,
            CountedText.of("mcr.mchjong.hand", 1, view.handNumber(), view.remaining()),
            new Indicator(Component.translatable("mcr.mchjong.indicator_round", wind(view.roundWind() - 27), view.handNumber()),
                java.util.stream.IntStream.range(0, 4).mapToObj(i -> wind(Math.floorMod(i - view.dealer(), 4))).toList()));
    }
    static TableBoardState live(SichuanView view) {
        var seats = java.util.stream.IntStream.range(0, 4).mapToObj(i -> {
            var s = view.seats().get(i);
            return new Seat(view.scores().get(i), s.hand(), s.drawn(), s.melds(), s.river().stream()
                .map(d -> new Discard(d.tile(), d.claimed(), false, false)).toList(), List.of(), view.result() != null, MahjongVariant.SICHUAN);
        }).toList();
        return new TableBoardState(view.viewerSeat(), 4, view.dealer(), view.handNumber() - 1, -1, -1, view.turn(), view.wall().remaining(), seats,
            view.focus() < 0 ? null : new Focus(view.focus()), false, false, view.result() != null,
            CountedText.of("sichuan.mchjong.hand", 2, view.handNumber(), view.rules().matchHands(), view.wall().remaining()),
            new Indicator(Component.translatable("sichuan.mchjong.indicator_round", view.handNumber(), view.rules().matchHands()),
                view.seats().stream().map(TableBoardState::voidLabel).toList()));
    }
    static TableBoardState live(TaiwanSession.View view) {
        var game = view.game();
        var seats = java.util.stream.IntStream.range(0, 4).mapToObj(i -> {
            var player = game.seats().get(i);
            var hand = i == game.recipient() ? player.concealed() : java.util.Collections.nCopies(player.concealedCount(), Tile.HIDDEN);
            return new Seat(view.scores().get(i), hand, player.drawn(), player.melds(), player.river().stream()
                .map(t -> new Discard(t, false, false, false)).toList(), player.flowers().stream().map(FlowerTile::id).toList(), false, MahjongVariant.TAIWAN);
        }).toList();
        int dealer = game.dealer();
        int round = (game.roundWind() - Tile.EAST) * 4 + dealer;
        var caption = Component.translatable("taiwan.mchjong.round", wind(game.roundWind() - Tile.EAST), dealer + 1, game.continuation());
        return new TableBoardState(game.recipient(), 4, dealer, round, -1, -1, game.turn(), game.drawable(), seats,
            game.focus() == null ? null : new Focus(game.focus().tile()), false, false, false, caption,
            new Indicator(caption, java.util.stream.IntStream.range(0, 4).mapToObj(i -> wind(Math.floorMod(i - dealer, 4))).toList()));
    }
    TableBoardState replay(int viewer) {
        if (ClientVariantDefinitions.get(seats.getFirst().variant()).hidesOtherReplayHands()) {
            var visible = java.util.stream.IntStream.range(0, players).mapToObj(i -> {
                var p = seats.get(i);
                return new Seat(p.points(), i == viewer ? p.hand() : java.util.Collections.nCopies(p.hand().size(), Tile.HIDDEN),
                    i == viewer ? p.drawn() : Tile.ABSENT, taiwanMelds(p.melds(), i, viewer), p.river(), p.norths(), false, p.variant());
            }).toList();
            return new TableBoardState(viewer,players,dealer,round,honba,riichiSticks,turn,remaining,visible,focus,
                true,true,false,roundLabel,indicator);
        }
        return new TableBoardState(viewer, players, dealer, round, honba, riichiSticks, turn, remaining, seats, focus,
            true, true, true, roundLabel, indicator);
    }
    static List<Meld> taiwanMelds(List<Meld> melds, int owner, int viewer) {
        return melds.stream().map(m -> m.closed() && owner != viewer
            ? new Meld(m.type(),java.util.Collections.nCopies(4,Tile.HIDDEN),owner,Tile.ABSENT) : m).toList();
    }
    static TableBoardState replay(TaiwanReplayPlayback.Frame frame) {
        var state = frame.state();
        var seats = java.util.stream.IntStream.range(0,4).mapToObj(i -> {
            var p = state.players().get(i);
            return new Seat(frame.scores().get(i),p.hand(),i == state.turn() && p.hand().contains(state.drawn()) ? state.drawn() : Tile.ABSENT,
                p.melds(),p.river().stream().map(t -> new Discard(t,false,false,false)).toList(),p.flowers().stream().map(FlowerTile::id).toList(),false,MahjongVariant.TAIWAN);
        }).toList();
        int dealer = state.opening().dealer();
        var label = Component.translatable("taiwan.mchjong.round",wind(state.roundWind()-Tile.EAST),dealer+1,state.continuation());
        return new TableBoardState(0,4,dealer,(state.roundWind()-Tile.EAST)*4+dealer,-1,-1,state.turn(),frame.drawable(),seats,
            state.offer() == null ? null : new Focus(state.offer().tile()),true,true,false,label,
            new Indicator(label,java.util.stream.IntStream.range(0,4).mapToObj(i -> wind(Math.floorMod(i-dealer,4))).toList()));
    }
    static TableBoardState replay(SichuanReplayPlayback.Frame frame, int viewer) {
        var state = frame.state();
        var seats = java.util.stream.IntStream.range(0, 4).mapToObj(i -> {
            var p = frame.seats().get(i);
            return new Seat(frame.scores().get(i), p.hand(), p.drawn(), p.melds(), p.river().stream()
                .map(d -> new Discard(d.tile(), d.claimed(), false, false)).toList(), List.of(), true, MahjongVariant.SICHUAN);
        }).toList();
        return new TableBoardState(viewer, 4, state.wall().dealer(), 0, -1, -1, state.turn(), (int) state.wall().slots().stream().filter(t -> t != Tile.ABSENT).count(), seats,
            state.focus() < 0 ? null : new Focus(state.focus()), true, true, true, Component.empty(),
            new Indicator(Component.translatable("sichuan.mchjong.indicator_round", state.handNumber(), state.rules().matchHands()),
                frame.seats().stream().map(TableBoardState::voidLabel).toList()));
    }
    static TableBoardState replay(ReplayMatch match, ReplayHand hand, ReplayPlayback.Frame frame, int viewerSeat) {
        var event = frame.event();
        return new TableBoardState(viewerSeat, match.payload(RiichiReplay.class).rules().players(), hand.dealer(), hand.round(), hand.honba(), hand.sticks(),
            event != null ? event.seat() : -1, -1, frame.seats().stream().map(TableBoardState::seat).toList(),
            event != null && event.tile() >= 0 ? new Focus(event.tile()) : null, true, true, true, round(hand.round(), match.payload(RiichiReplay.class).rules().players()), null);
    }
}
