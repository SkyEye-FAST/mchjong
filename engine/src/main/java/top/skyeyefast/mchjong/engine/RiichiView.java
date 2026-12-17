package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** The live S2C view. Private hands are redacted; completed replays use a separate authorized channel. */
public record RiichiView(UUID tableId, long revision, long decision, int handNumber, RiichiRules rules, Phase phase,
                        int viewerSeat, int dealer, int round, int honba, int riichiSticks,
                        int turn, int remaining, int wallBreak, List<Integer> wall, Focus focus,
                        List<Seat> seats, List<RiichiAction> actions, List<Win> wins,
                        String result, List<Integer> deltas, List<Double> finalScores, List<Double> finalUma,
                        TimeControl timeControl, List<TimeControl.Clock> clocks, List<Integer> finalRanks,
                        PlayerHandVisibility playerHandVisibility, boolean openHands, ExitVote exitVote, ManualHandlingView handling, RiichiAutoPlay autoPlay,
                        boolean ronBlocked, int riichiHan, Map<Integer, Long> riichiSafeTiles,
                        List<ExternalBot> externalBots, SettlementTiming.View settlement, List<PointTransfer> transfers,
                        Washizu washizu) {
    public enum Phase { SHUFFLE, BUILD_WALL, DEAL, DRAW, TURN, REACTION, HAND_END, MATCH_END }
    // ronBlocked and riichiHan describe only the recipient. riichiHan is the
    // established declaration, or the current declaration's one/two-han value.
    // riichiSafeTiles contains public passed-discard kind masks, keyed by target seat.
    public record Seat(boolean entityBot, String name, boolean occupied, boolean bot, boolean ready, int points,
                       List<Integer> hand, int drawn, List<Meld> melds, List<RiichiDiscard> river,
                       List<Integer> norths, boolean riichi, boolean exposed, boolean doubleRiichi) {
        public Seat {
            hand = List.copyOf(hand); melds = List.copyOf(melds); river = List.copyOf(river);
            norths = List.copyOf(norths);
        }
    }
    /** An added kong keeps the original pon's position, so the final meld order cannot establish kan liability. */
    public record Win(int seat, int from, int tile, HandScore score, List<String> circumstances, Integer kanPao) {
        public Win {
            if (circumstances != null) circumstances = List.copyOf(circumstances);
            if (kanPao != null && (kanPao < -1 || kanPao > 3 || kanPao == seat))
                throw new IllegalArgumentException("Invalid four-kong payer");
        }
        public Win(int seat, int from, int tile, HandScore score) {
            this(seat, from, tile, score, List.of(), -1);
        }
    }
    /** A declaration or discard is public, even while its reaction window is open. */
    public record Focus(int seat, int tile, boolean declaration, int index) {}
    /** Public Washizu mahjong series progress and team stake ledger; null for other presets. */
    public record Washizu(int hanchan, int totalHanchan,
                          int challengerInitial, int challengerRemaining,
                          int defenderInitial, int defenderRemaining,
                          List<Charge> charges, Outcome outcome) {
        public enum Team { CHALLENGER, DEFENDER }
        public enum Reason { DIRECT_TRANSFER, END_OF_HANCHAN }
        public enum Outcome { NONE, CHALLENGER, DEFENDER }
        public record Charge(Team team, int amount, Reason reason) {
            public Charge {
                Objects.requireNonNull(team);
                Objects.requireNonNull(reason);
                if (amount <= 0) throw new IllegalArgumentException("Invalid stake charge amount");
            }
        }

        public Washizu {
            charges = charges == null ? List.of() : List.copyOf(charges);
            Objects.requireNonNull(outcome);
            if (hanchan < 1 || totalHanchan < 1 || hanchan > totalHanchan
                || challengerInitial <= 0 || defenderInitial <= 0
                || challengerRemaining < 0 || challengerRemaining > challengerInitial
                || defenderRemaining < 0 || defenderRemaining > defenderInitial)
                throw new IllegalArgumentException("Invalid Washizu series view");
        }
    }
    public boolean exhaustiveDraw() { return result.equals("exhaustive") && wins.isEmpty(); }

    public RiichiView {
        wall = List.copyOf(wall); seats = List.copyOf(seats); actions = List.copyOf(actions);
        wins = List.copyOf(wins); deltas = List.copyOf(deltas); finalScores = List.copyOf(finalScores);
        finalUma = List.copyOf(finalUma);
        clocks = List.copyOf(clocks); finalRanks = List.copyOf(finalRanks);
        riichiSafeTiles = Map.copyOf(riichiSafeTiles);
        externalBots = List.copyOf(externalBots);
        transfers = List.copyOf(transfers);
    }

    static RiichiView project(RiichiGame game, int viewer, SpectatorHandVisibility spectatorVisibility) {
        var seats = new ArrayList<RiichiView.Seat>();
        RiichiView.Focus focus = null;
        // The draw reveals only tenpai hands publicly, even in rooms that allow looking at other hands during play.
        boolean reveal = game.result.equals("exhaustive") && game.wins.isEmpty();
        for (int seat = 0; seat < game.rules.players(); seat++) {
            RiichiPlayerState player = game.players[seat];
            boolean visible = seat == viewer || game.exposed[seat] || !reveal && (game.openHands
                || viewer >= 0 && game.playerHandVisibility.reveals(game.players[viewer].riichi)
                || viewer < 0 && spectatorVisibility.reveals(game.playerHandVisibility));
            List<Integer> hand = new ArrayList<>(player.hand);
            boolean washizu = game.rules.preset() == RiichiPreset.WASHIZU;
            if (game.manual || player.autoPlay.sort()) hand.sort(game.rules.handOrder());
            if (player.drawn >= 0 && (game.manual || player.autoPlay.sort() || !washizu && seat != viewer)
                && hand.remove(Integer.valueOf(player.drawn))) hand.add(player.drawn);
            if (game.phase == RiichiGame.Phase.REACTION && seat == game.lastFrom)
                focus = new RiichiView.Focus(seat, game.lastTile, game.pending != null,
                    game.pending == null ? player.river.size() - 1 : hand.indexOf(game.lastTile));
            // Other viewers see a drawn-tile gap only while the real drawn tile remains at the rightmost slot.
            boolean showDrawn = player.drawn >= 0 && (seat == viewer || !hand.isEmpty() && hand.get(hand.size() - 1) == player.drawn);
            if (!visible) hand.replaceAll(tile -> game.rules.glassTile(tile) ? tile : Tile.HIDDEN);
            int drawn = !showDrawn ? Tile.ABSENT
                : visible || game.rules.glassTile(player.drawn) ? player.drawn : Tile.HIDDEN;
            seats.add(new RiichiView.Seat(player.member.entityBot, player.member.name, player.member.id != null, player.member.bot, player.member.ready, player.points,
                hand, drawn,
                player.melds, player.river, player.norths, player.riichi, game.exposed[seat], player.doubleRiichi));
        }
        boolean ura = game.rules.uraDora() && game.wins.stream().anyMatch(win -> game.players[win.seat()].riichi);
        var clocks = new ArrayList<TimeControl.Clock>();
        for (int seat = 0; seat < game.rules.players(); seat++)
            clocks.add(new TimeControl.Clock(game.moveTicks[seat], game.reserveTicks[seat], game.clockActive(seat)));
        return new RiichiView(game.tableId, game.session.revision, game.session.decision, game.handNumber, game.rules, RiichiView.Phase.valueOf(game.phase.name()), viewer, game.dealer, game.round, game.honba, game.riichiSticks,
            game.turn, game.wall == null ? 0 : game.wall.remaining(), game.wall == null ? 0 : game.wall.breakOffset,
            game.wall == null ? List.of() : game.manual ? game.handling.wallView(game, ura) : game.wall.publicTiles(ura), focus, seats, game.actions(viewer), game.wins, game.result, game.deltas, game.finalScores, game.finalUma,
            game.timeControl, clocks, game.finalRanks, game.playerHandVisibility, game.openHands, game.session.exitVote, game.manual ? game.handling.view(game) : null,
            viewer < 0 || game.manual ? null : game.players[viewer].autoPlay,
            viewer >= 0 && (game.players[viewer].temporaryFuriten || game.players[viewer].riichiFuriten),
            viewer < 0 ? 0 : game.players[viewer].doubleRiichi || game.players[viewer].firstTurn && game.uninterrupted ? 2 : 1,
            game.recorder == null ? Map.of() : game.recorder.riichiSafeTiles(),
            game.session.externalBots(), game.session.settlementView(), game.transfers, game.session.washizuView());
    }
}
