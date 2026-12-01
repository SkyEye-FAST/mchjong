package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A recipient-specific position. Only playback may construct the all-hands view. */
public record ZungJungView(long revision, long decision, int handNumber, ZungJungGame.Phase phase,
                          int viewerSeat, int dealer, int turn, int remaining, int replacementsTaken,
                          ZungJungOpening opening, List<Integer> wall, Focus focus, List<Seat> seats,
                          List<ZungJungAction> actions, boolean responded, ZungJungSettlement result,
                          ManualHandlingView handling) {
    public ZungJungView {
        Objects.requireNonNull(phase);
        wall = List.copyOf(wall);
        seats = List.copyOf(seats);
        actions = List.copyOf(actions);
        boolean unopened = phase == ZungJungGame.Phase.SHUFFLE || phase == ZungJungGame.Phase.BUILD_WALL;
        boolean ended = phase == ZungJungGame.Phase.HAND_END || phase == ZungJungGame.Phase.MATCH_END;
        boolean reacting = phase == ZungJungGame.Phase.REACTION;
        if (revision < 1 || decision < 1 || handNumber < 1 || handNumber > ZungJungGame.MATCH_HANDS
            || viewerSeat < -2 || viewerSeat > 3 || dealer != (handNumber - 1) % 4 || turn < 0 || turn > 3
            || remaining < 0 || remaining > ZungJungWallLayout.SLOTS - ZungJungWallLayout.DEAD_WALL
            || replacementsTaken < 0 || replacementsTaken > 16 || seats.size() != 4 || wall.size() != ZungJungWallLayout.SLOTS
            || actions.size() > 32 || (opening == null) != unopened || opening != null && opening.dealer() != dealer
            || (unopened || phase == ZungJungGame.Phase.DEAL) && handling == null || handling != null && handling.diceThree() != 0
            || ended != (result != null) || ended && (phase == ZungJungGame.Phase.MATCH_END) != (handNumber == ZungJungGame.MATCH_HANDS)
            || reacting != (focus != null) || focus != null && focus.seat() != turn
            || viewerSeat < 0 && (!actions.isEmpty() || responded) || responded && (!reacting || !actions.isEmpty())
            || reacting && viewerSeat == turn && (responded || !actions.isEmpty())
            || !reacting && phase != ZungJungGame.Phase.BUILD_WALL && viewerSeat != turn && !actions.isEmpty()
            || ended && !actions.isEmpty())
            throw new IllegalArgumentException("Invalid Zung Jung view");
        if (wall.stream().anyMatch(tile -> tile != Tile.HIDDEN && tile != Tile.ABSENT)
            || !unopened && wall.stream().filter(tile -> tile == Tile.HIDDEN).count() != remaining + ZungJungWallLayout.DEAD_WALL)
            throw new IllegalArgumentException("Invalid Zung Jung wall visibility");
        for (int seat = 0; seat < 4; seat++) {
            var player = seats.get(seat);
            boolean visible = visible(phase, viewerSeat, seat, result);
            if (player.wind() != Tile.EAST + Math.floorMod(seat - dealer, 4)
                || player.hand().stream().anyMatch(tile -> visible ? !ordinary(tile) : tile != Tile.HIDDEN)
                || !visible && player.drawn() >= 0)
                throw new IllegalArgumentException("Invalid Zung Jung hand visibility");
        }
    }

    public record Seat(int wind, int points, List<Integer> hand, int drawn, List<Meld> melds, List<ZungJungDiscard> river) {
        public Seat {
            hand = List.copyOf(hand);
            melds = List.copyOf(melds);
            river = List.copyOf(river);
            if (wind < Tile.EAST || wind > Tile.NORTH || hand.size() > 14 || melds.size() > 4
                || drawn != Tile.ABSENT && !hand.contains(drawn) || river.size() > ZungJungWallLayout.SLOTS)
                throw new IllegalArgumentException("Invalid Zung Jung seat");
            for (var meld : melds) {
                int size = switch (meld.type()) {
                    case SEQUENCE, TRIPLET -> 3;
                    case OPEN_QUAD, CONCEALED_QUAD, ADDED_QUAD -> 4;
                };
                if (meld.tiles().size() != size || meld.tiles().stream().anyMatch(tile -> !ordinary(tile))
                    || meld.fromSeat() < 0 || meld.fromSeat() > 3
                    || (meld.closed() ? meld.calledTile() != Tile.ABSENT : !meld.tiles().contains(meld.calledTile())))
                    throw new IllegalArgumentException("Invalid Zung Jung meld");
            }
        }
    }

    public record Focus(int seat, int tile, boolean addedKong) {
        public Focus {
            if (seat < 0 || seat > 3 || !ordinary(tile)) throw new IllegalArgumentException("Invalid Zung Jung focus");
        }
    }

    private static boolean ordinary(int tile) { return tile >= 0 && tile < ZungJungWallLayout.SLOTS; }

    private static boolean visible(ZungJungGame.Phase phase, int viewer, int seat, ZungJungSettlement result) {
        return viewer == -2 || viewer == seat && phase != ZungJungGame.Phase.DEAL
            || result != null && result.win() != null && result.win().winner() == seat;
    }

    static ZungJungView project(ZungJungGame game, int viewerSeat, boolean allowActions, boolean replay) {
        if (viewerSeat < -1 || viewerSeat > 3) throw new IllegalArgumentException("Invalid Zung Jung viewer seat");
        int viewer = replay ? -2 : viewerSeat;
        var seats = new ArrayList<Seat>(4);
        for (int seat = 0; seat < 4; seat++) {
            boolean visible = visible(game.phase(), viewer, seat, game.result());
            var hand = game.hand(seat);
            int drawn = game.drawn(seat);
            seats.add(new Seat(game.seatWind(seat), game.points(seat), visible ? hand : Collections.nCopies(hand.size(), Tile.HIDDEN),
                visible || drawn == Tile.ABSENT ? drawn : Tile.HIDDEN, game.melds(seat), game.river(seat)));
        }
        Focus focus = game.phase() == ZungJungGame.Phase.REACTION ? new Focus(game.turn(), game.claimTile(), game.robbingKong()) : null;
        return new ZungJungView(game.revision(), game.decision(), game.handNumber(), game.phase(), viewer, game.dealer(),
            game.turn(), game.remaining(), game.replacementsTaken(), game.opening(), game.publicWall(), focus, seats,
            viewer >= 0 && allowActions ? game.actions(viewer) : List.of(), viewer >= 0 && game.responded(viewer),
            game.result(), game.handlingView());
    }
}
