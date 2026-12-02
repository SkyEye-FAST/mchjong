package top.skyeyefast.mchjong.hongkong.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import top.skyeyefast.mchjong.engine.FlowerTile;
import top.skyeyefast.mchjong.engine.ManualHandlingView;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.Tile;

/** A recipient-specific position. Only playback may construct the all-hands view. */
public record HongKongView(long revision, long decision, HongKongRules rules, int handNumber, HongKongGame.Phase phase,
                          int viewerSeat, int dealer, int turn, int remaining, int replacementsTaken,
                          HongKongOpening opening, List<Integer> wall, Focus focus, List<Seat> seats,
                          List<HongKongAction> actions, boolean responded, HongKongSettlement result,
                          ManualHandlingView handling, boolean dealingFlowers, int flowerOffer) {
    public HongKongView {
        Objects.requireNonNull(phase);
        Objects.requireNonNull(rules);
        wall = List.copyOf(wall);
        seats = List.copyOf(seats);
        actions = List.copyOf(actions);
        int size = rules.requiredTiles().size();
        boolean unopened = phase == HongKongGame.Phase.SHUFFLE || phase == HongKongGame.Phase.BUILD_WALL;
        boolean ended = phase == HongKongGame.Phase.HAND_END || phase == HongKongGame.Phase.MATCH_END;
        boolean reacting = phase == HongKongGame.Phase.REACTION;
        if (revision < 1 || decision < 1 || handNumber < 1 || handNumber > HongKongGame.MATCH_HANDS
            || viewerSeat < -2 || viewerSeat > 3 || dealer != (handNumber - 1) % 4 || turn < 0 || turn > 3
            || remaining < 0 || remaining > size || replacementsTaken < 0 || replacementsTaken > size - remaining
            || seats.size() != 4 || wall.size() != size || actions.size() > 32
            || (opening == null) != unopened || opening != null && opening.dealer() != dealer
            || (unopened || phase == HongKongGame.Phase.DEAL) && handling == null
            || handling != null && (opening == null ? handling.diceThree() != 0 : handling.diceThree() != opening.thirdDie())
            || dealingFlowers && (!rules.flowers() || phase != HongKongGame.Phase.DRAW && !ended)
            || flowerOffer != Tile.ABSENT && (!rules.flowers() || !Tile.isFlower(flowerOffer) || phase != HongKongGame.Phase.DRAW)
            || ended != (result != null) || ended && (phase == HongKongGame.Phase.MATCH_END) != (handNumber == HongKongGame.MATCH_HANDS)
            || reacting != (focus != null) || focus != null && focus.seat() != turn
            || viewerSeat < 0 && (!actions.isEmpty() || responded) || responded && (!reacting || !actions.isEmpty())
            || reacting && viewerSeat == turn && (responded || !actions.isEmpty())
            || !reacting && phase != HongKongGame.Phase.BUILD_WALL && viewerSeat != turn && !actions.isEmpty()
            || ended && !actions.isEmpty())
            throw new IllegalArgumentException("Invalid Hong Kong view");
        if (wall.stream().anyMatch(tile -> tile != Tile.HIDDEN && tile != Tile.ABSENT)
            || !unopened && wall.stream().filter(tile -> tile == Tile.HIDDEN).count() != remaining)
            throw new IllegalArgumentException("Invalid Hong Kong wall visibility");
        for (int seat = 0; seat < 4; seat++) {
            var player = seats.get(seat);
            boolean visible = visible(phase, viewerSeat, seat, result);
            if (player.wind() != Tile.EAST + Math.floorMod(seat - dealer, 4) || !rules.flowers() && !player.flowers().isEmpty()
                || player.hand().stream().anyMatch(tile -> visible
                    ? !ordinary(tile) && !(rules.flowers() && Tile.isFlower(tile)
                        && (dealingFlowers || viewerSeat == -2 && phase == HongKongGame.Phase.DEAL))
                    : tile != Tile.HIDDEN)
                || !visible && player.drawn() >= 0)
                throw new IllegalArgumentException("Invalid Hong Kong hand visibility");
        }
    }

    public int prevailingWind() { return Tile.EAST + (handNumber - 1) / 4; }

    public record Seat(int wind, int points, List<Integer> hand, int drawn, List<Meld> melds,
                       List<HongKongDiscard> river, List<FlowerTile> flowers) {
        public Seat {
            hand = List.copyOf(hand);
            melds = List.copyOf(melds);
            river = List.copyOf(river);
            flowers = List.copyOf(flowers);
            if (wind < Tile.EAST || wind > Tile.NORTH || hand.size() > 14 || melds.size() > 4
                || drawn != Tile.ABSENT && !hand.contains(drawn) || river.size() > 136
                || flowers.stream().distinct().count() != flowers.size())
                throw new IllegalArgumentException("Invalid Hong Kong seat");
            for (var meld : melds) {
                int size = meld.quad() ? 4 : 3;
                if (meld.tiles().size() != size || meld.tiles().stream().anyMatch(tile -> !ordinary(tile))
                    || meld.fromSeat() < 0 || meld.fromSeat() > 3
                    || (meld.closed() ? meld.calledTile() != Tile.ABSENT : !meld.tiles().contains(meld.calledTile())))
                    throw new IllegalArgumentException("Invalid Hong Kong meld");
            }
        }
    }

    public record Focus(int seat, int tile, HongKongGame.Claim claim) {
        public Focus {
            Objects.requireNonNull(claim);
            if (seat < 0 || seat > 3 || !ordinary(tile)) throw new IllegalArgumentException("Invalid Hong Kong focus");
        }
    }

    private static boolean ordinary(int tile) { return tile >= 0 && tile < 136; }

    private static boolean visible(HongKongGame.Phase phase, int viewer, int seat, HongKongSettlement result) {
        return viewer == -2 || viewer == seat && phase != HongKongGame.Phase.DEAL
            || result != null && result.win() != null && result.win().winner() == seat;
    }

    static HongKongView project(HongKongGame game, int viewerSeat, boolean allowActions, boolean replay) {
        if (viewerSeat < -1 || viewerSeat > 3) throw new IllegalArgumentException("Invalid Hong Kong viewer seat");
        int viewer = replay ? -2 : viewerSeat;
        var seats = new ArrayList<Seat>(4);
        for (int seat = 0; seat < 4; seat++) {
            boolean visible = visible(game.phase(), viewer, seat, game.result());
            var hand = game.hand(seat);
            int drawn = game.drawn(seat);
            seats.add(new Seat(game.seatWind(seat), game.points(seat), visible ? hand : Collections.nCopies(hand.size(), Tile.HIDDEN),
                visible || drawn == Tile.ABSENT ? drawn : Tile.HIDDEN, game.melds(seat), game.river(seat), game.flowers(seat)));
        }
        Focus focus = game.phase() == HongKongGame.Phase.REACTION ? new Focus(game.turn(), game.claimTile(), game.claim()) : null;
        return new HongKongView(game.revision(), game.decision(), game.rules(), game.handNumber(), game.phase(), viewer, game.dealer(),
            game.turn(), game.remaining(), game.replacementsTaken(), game.opening(), game.publicWall(), focus, seats,
            viewer >= 0 && allowActions ? game.actions(viewer) : List.of(), viewer >= 0 && game.responded(viewer),
            game.result(), game.handlingView(), game.dealingFlowers(), game.flowerOffer());
    }
}
