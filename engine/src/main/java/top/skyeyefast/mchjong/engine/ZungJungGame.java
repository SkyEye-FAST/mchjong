package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static top.skyeyefast.mchjong.engine.ZungJungAction.Type.*;

/** Server-owned match. Seats are fixed indices in turn order. */
public final class ZungJungGame {
    public enum Phase { SHUFFLE, BUILD_WALL, DEAL, DRAW, TURN, REACTION, HAND_END, MATCH_END }

    public static final int MATCH_HANDS = 16;
    static final long WALL_SEED_STEP = 0x9e3779b97f4a7c15L;

    private final long seed;
    private final boolean manual;
    private final List<Integer> stock;
    private final ManualHandling handling = new ManualHandling();
    private final Player[] players = {new Player(), new Player(), new Player(), new Player()};
    private final ZungJungAction[] replies = new ZungJungAction[4];
    private final List<ZungJungGameState.Move> moves = new ArrayList<>();
    private ZungJungGameState.Deal deal;
    private ZungJungWall wall;
    private List<List<ZungJungAction>> choices;
    private Phase phase;
    private int handNumber;
    private int turn;
    private long decision;
    private long revision = 1;
    private int claimTile = Tile.ABSENT;
    private boolean robbingKong;
    private boolean replacementDraw;
    private ZungJungSettlement result;

    private static final class Player {
        final List<Integer> hand = new ArrayList<>();
        final List<Meld> melds = new ArrayList<>();
        final List<ZungJungDiscard> river = new ArrayList<>();
        int drawn = Tile.ABSENT;
        int points;
    }

    private final ManualHandling.Host handlingHost = new ManualHandling.Host() {
        @Override public ManualHandling.Stage stage() {
            return switch (phase) {
                case SHUFFLE -> ManualHandling.Stage.SHUFFLE;
                case BUILD_WALL -> ManualHandling.Stage.BUILD_WALL;
                case DEAL -> ManualHandling.Stage.DEAL;
                case DRAW -> ManualHandling.Stage.DRAW;
                default -> ManualHandling.Stage.NONE;
            };
        }

        @Override public int seats() { return 4; }
        @Override public int dealer() { return ZungJungGame.this.dealer(); }
        @Override public int turn() { return turn; }
        @Override public int packetSize(int packet) { return ZungJungWallLayout.packetSize(packet); }
        @Override public void phase(ManualHandling.Stage stage) { changePhase(Phase.valueOf(stage.name())); }
        @Override public void shuffled() { wall = new ZungJungWall(deal); }
        @Override public void opened() { /* The sealed dice become public when the deal starts. */ }
        @Override public void packet(int seat, int count) {
            var plan = ZungJungWallLayout.initialDeal(deal.opening());
            int offset = ZungJungWallLayout.packetOffset(handling.packets);
            for (int index = offset; index < offset + count; index++) take(plan.get(index));
        }
        @Override public void dealt() {
            turn = dealer();
            changePhase(Phase.TURN);
        }
        @Override public void draw() { drawNow(); }
        @Override public void next(int seat) { turn = (seat + 1) % 4; }
        @Override public void revised() { rebuildChoices(); }
    };

    public ZungJungGame(long seed) { this(seed, ZungJungWall.STOCK, false); }

    public ZungJungGame(long seed, List<Integer> stock, boolean manual) {
        this(seed, stock, manual, 1, ZungJungWall.shuffled(0, stock, seed, List.of(0, 0, 0, 0)));
    }

    /** Private physical placement for deterministic engine scenarios. */
    public ZungJungGame(long seed, List<Integer> physicalWall, ZungJungOpening opening, boolean manual) {
        this(seed, ZungJungWall.STOCK, manual, 1, new ZungJungGameState.Deal(opening, physicalWall, List.of(0, 0, 0, 0)));
    }

    private ZungJungGame(long seed, List<Integer> stock, boolean manual, int number, ZungJungGameState.Deal deal) {
        if (!ZungJungWall.validStock(stock)) throw new IllegalArgumentException("Invalid Zung Jung stock");
        this.seed = seed;
        this.stock = List.copyOf(stock);
        this.manual = manual;
        handNumber = number;
        startHand(deal);
    }

    private void startHand(ZungJungGameState.Deal nextDeal) {
        if (nextDeal.opening().dealer() != (handNumber - 1) % 4)
            throw new IllegalArgumentException("Zung Jung opening belongs to another dealer");
        deal = nextDeal;
        turn = dealer();
        result = null;
        claimTile = Tile.ABSENT;
        robbingKong = false;
        replacementDraw = false;
        moves.clear();
        handling.reset();
        for (int seat = 0; seat < 4; seat++) {
            players[seat] = new Player();
            players[seat].points = deal.startingPoints().get(seat);
        }
        wall = manual ? null : new ZungJungWall(deal);
        if (manual) changePhase(Phase.SHUFFLE);
        else {
            ZungJungWallLayout.initialDeal(deal.opening()).forEach(this::take);
            changePhase(Phase.TURN);
        }
    }

    private void take(ZungJungWallLayout.Take take) {
        var player = players[take.seat()];
        int tile = wall.take(take.slot());
        player.hand.add(tile);
        player.hand.sort(Tile.ORDER);
        if (take.seat() == dealer()) player.drawn = tile;
    }

    public boolean nextHand() { return nextHand(seed + WALL_SEED_STEP * handNumber); }

    boolean nextHand(long wallSeed) {
        if (phase != Phase.HAND_END) return false;
        handNumber++;
        var points = points();
        startHand(ZungJungWall.shuffled((handNumber - 1) % 4, stock, wallSeed, points));
        revision++;
        return true;
    }

    public ZungJungGameState save() {
        return new ZungJungGameState(ZungJungGameState.FORMAT, seed, manual, stock, handNumber, decision, revision, deal, moves);
    }

    public static ZungJungGame restore(ZungJungGameState state) {
        var game = new ZungJungGame(state.seed(), state.stock(), state.manual(), state.handNumber(), state.deal());
        state.moves().forEach(game::applyRecorded);
        if (state.decision() < game.decision || state.revision() < game.revision)
            throw new IllegalArgumentException("Invalid saved Zung Jung decision tokens");
        // Any request issued before restore must be stale, including partial responses.
        game.decision = state.decision() + 1;
        game.revision = state.revision() + 1;
        return game;
    }

    static ZungJungGame replayHand(ZungJungReplayHand hand) {
        return new ZungJungGame(0, ZungJungWall.STOCK, hand.manual(), hand.number(), hand.deal());
    }

    void applyRecorded(ZungJungGameState.Move move) {
        int index = actions(move.seat()).indexOf(move.action());
        if (!act(move.seat(), decision, index)) throw new IllegalArgumentException("Zung Jung move was not issued");
    }

    public Phase phase() { return phase; }
    public long decision() { return decision; }
    public long revision() { return revision; }
    public int handNumber() { return handNumber; }
    public int dealer() { return deal.opening().dealer(); }
    public int turn() { return turn; }
    public int seatWind(int seat) { return Tile.EAST + Math.floorMod(seat - dealer(), 4); }
    public boolean manual() { return manual; }
    public int remaining() { return wall == null ? ZungJungWallLayout.SLOTS - ZungJungWallLayout.DEAD_WALL : wall.remaining(); }
    public int replacementsTaken() { return wall == null ? 0 : wall.replacementsTaken(); }
    public ZungJungOpening opening() { return phase == Phase.SHUFFLE || phase == Phase.BUILD_WALL ? null : deal.opening(); }
    public int points(int seat) { return players[seat].points; }
    List<Integer> points() { return Arrays.stream(players).map(player -> player.points).toList(); }
    public int drawn(int seat) { return players[seat].drawn; }
    public List<Integer> hand(int seat) { return List.copyOf(players[seat].hand); }
    public List<Meld> melds(int seat) { return List.copyOf(players[seat].melds); }
    public List<ZungJungDiscard> river(int seat) { return List.copyOf(players[seat].river); }
    public ZungJungSettlement result() { return result; }

    /** Pass the server-authorized seat, or -1 for a spectator. */
    public ZungJungView view(int viewerSeat) { return ZungJungView.project(this, viewerSeat, true, false); }
    ZungJungView replayView() { return ZungJungView.project(this, -1, false, true); }
    boolean physicalPhase() { return manual && handlingHost.stage() != ManualHandling.Stage.NONE; }
    boolean responded(int seat) { return replies[seat] != null; }
    int claimTile() { return claimTile; }
    boolean robbingKong() { return robbingKong; }

    List<Integer> publicWall() {
        if (wall == null) return Collections.nCopies(ZungJungWallLayout.SLOTS, Tile.ABSENT);
        var tiles = wall.tiles();
        var visible = new ArrayList<Integer>(tiles.size());
        for (int slot = 0; slot < tiles.size(); slot++) {
            boolean built = phase != Phase.BUILD_WALL || (handling.builtWalls & 1 << ZungJungWallLayout.side(slot)) != 0;
            visible.add(built && tiles.get(slot) >= 0 ? Tile.HIDDEN : Tile.ABSENT);
        }
        return List.copyOf(visible);
    }

    ManualHandlingView handlingView() {
        if (!manual) return null;
        int count = 0;
        int slot = -1;
        if (phase == Phase.DEAL) {
            count = ZungJungWallLayout.packetSize(handling.packets);
            slot = ZungJungWallLayout.initialDeal(deal.opening()).get(ZungJungWallLayout.packetOffset(handling.packets)).slot();
        } else if (phase == Phase.DRAW) {
            count = 1;
            slot = wall.nextSlot(handling.replacement);
        }
        var opening = opening();
        return new ManualHandlingView(handling.builtWalls, slot, count,
            opening == null ? 0 : opening.firstDie(), opening == null ? 0 : opening.secondDie(), 0, handling.diceHeld);
    }

    public List<ZungJungAction> actions(int seat) { return responded(seat) ? List.of() : choices.get(seat); }

    /** Rejects stale tokens, duplicate responses and unissued indices before mutating the game. */
    public boolean act(int seat, long expectedDecision, int index) {
        if (seat < 0 || seat >= 4 || expectedDecision != decision || responded(seat)
            || index < 0 || index >= choices.get(seat).size()) return false;
        var action = choices.get(seat).get(index);
        moves.add(new ZungJungGameState.Move(seat, action));
        if (physicalPhase()) handling.act(handlingHost, seat, ManualHandling.Action.valueOf(action.type().name()));
        else if (phase == Phase.REACTION) {
            replies[seat] = action;
            if (responsesComplete()) resolve();
        } else switch (action.type()) {
            case DRAW -> drawNow();
            case DISCARD -> discard(action.tiles().get(0));
            case WIN -> finish(win(seat, -1, drawn(seat)));
            case CONCEALED_KONG -> {
                var player = players[turn];
                player.hand.removeAll(action.tiles());
                player.melds.add(new Meld(Meld.Type.CONCEALED_QUAD, action.tiles(), turn, Tile.ABSENT));
                supplement();
            }
            case ADDED_KONG -> {
                claimTile = action.tiles().get(0);
                robbingKong = true;
                react();
            }
            default -> throw new IllegalStateException("Unexpected Zung Jung turn action");
        }
        revision++;
        return true;
    }

    private void discard(int tile) {
        var player = players[turn];
        player.hand.remove(Integer.valueOf(tile));
        player.river.add(new ZungJungDiscard(tile, false, tile == player.drawn));
        player.drawn = Tile.ABSENT;
        claimTile = tile;
        react();
    }

    private void react() {
        changePhase(Phase.REACTION);
        if (responsesComplete()) resolve();
    }

    private boolean responsesComplete() {
        for (int seat = 0; seat < 4; seat++)
            if (!choices.get(seat).isEmpty() && replies[seat] == null) return false;
        return true;
    }

    private void resolve() {
        int selected = -1, priority = 0;
        // Interception and claim precedence are independent of response arrival.
        for (int distance = 1; distance < 4; distance++) {
            int seat = (turn + distance) % 4;
            var reply = replies[seat];
            int candidate = reply == null ? 0 : switch (reply.type()) {
                case WIN -> 3;
                case PUNG, OPEN_KONG -> 2;
                case CHOW -> 1;
                default -> 0;
            };
            if (candidate > priority) { selected = seat; priority = candidate; }
        }
        if (priority == 3) {
            var result = win(selected, turn, claimTile);
            if (robbingKong) {
                players[turn].hand.remove(Integer.valueOf(claimTile));
                players[turn].drawn = Tile.ABSENT;
            } else markCalled();
            players[selected].hand.add(claimTile);
            players[selected].hand.sort(Tile.ORDER);
            finish(result);
        } else if (robbingKong) {
            completeAddedKong();
        } else if (selected >= 0) {
            claim(selected, replies[selected]);
        } else if (remaining() == 0) {
            finish(null);
        } else {
            turn = (turn + 1) % 4;
            claimTile = Tile.ABSENT;
            handling.replacement = false;
            changePhase(Phase.DRAW);
        }
    }

    private void markCalled() {
        var river = players[turn].river;
        int last = river.size() - 1;
        river.set(last, river.get(last).markCalled());
    }

    private void claim(int seat, ZungJungAction action) {
        var player = players[seat];
        player.hand.removeAll(action.tiles());
        var tiles = new ArrayList<>(action.tiles());
        tiles.add(claimTile);
        tiles.sort(Tile.ORDER);
        var type = switch (action.type()) {
            case CHOW -> Meld.Type.SEQUENCE;
            case PUNG -> Meld.Type.TRIPLET;
            case OPEN_KONG -> Meld.Type.OPEN_QUAD;
            default -> throw new IllegalStateException("Not a Zung Jung meld claim");
        };
        player.melds.add(new Meld(type, tiles, turn, claimTile));
        markCalled();
        turn = seat;
        claimTile = Tile.ABSENT;
        replacementDraw = false;
        if (type == Meld.Type.OPEN_QUAD) supplement();
        else changePhase(Phase.TURN);
    }

    private void completeAddedKong() {
        var player = players[turn];
        int kind = Tile.kind(claimTile);
        for (int index = 0; index < player.melds.size(); index++) {
            var meld = player.melds.get(index);
            if (meld.type() != Meld.Type.TRIPLET || meld.kind() != kind) continue;
            var tiles = new ArrayList<>(meld.tiles());
            tiles.add(claimTile);
            tiles.sort(Tile.ORDER);
            player.hand.remove(Integer.valueOf(claimTile));
            player.melds.set(index, new Meld(Meld.Type.ADDED_QUAD, tiles, meld.fromSeat(), meld.calledTile()));
            supplement();
            return;
        }
        throw new IllegalStateException("Zung Jung added kong has no original pung");
    }

    private void supplement() {
        players[turn].drawn = Tile.ABSENT;
        claimTile = Tile.ABSENT;
        robbingKong = false;
        handling.replacement = true;
        if (manual) changePhase(Phase.DRAW);
        else drawNow();
    }

    private void drawNow() {
        var player = players[turn];
        replacementDraw = handling.replacement;
        handling.replacement = false;
        player.drawn = wall.draw(replacementDraw);
        player.hand.add(player.drawn);
        player.hand.sort(Tile.ORDER);
        changePhase(Phase.TURN);
    }

    private ZungJungSettlement.Win win(int winner, int supplier, int tile) {
        var context = winningContext(winner);
        var concealed = new ArrayList<>(players[winner].hand);
        if (supplier >= 0) concealed.add(tile);
        // Robbing a kong is paid as a discard win, with the kong owner supplying the tile.
        int responsible = supplier < 0 ? -1 : discardResponsibility(winner, supplier, tile);
        return new ZungJungSettlement.Win(winner, supplier, responsible, tile, context,
            ZungJungHandAnalyzer.score(concealed, players[winner].melds, tile, context));
    }

    private int discardResponsibility(int winner, int supplier, int tile) {
        int responsible = supplier;
        int kind = Tile.kind(tile);
        // Calls can skip seats. Use the discard order up to and including the winner's last discard.
        for (int index = moves.size() - 1; index >= 0; index--) {
            var move = moves.get(index);
            if (move.action().type() != DISCARD) continue;
            int discarded = move.action().tiles().get(0);
            boolean matches = Tile.kind(discarded) == kind;
            if (move.seat() == winner) return matches ? -1 : responsible;
            if (matches) responsible = move.seat();
        }
        return responsible;
    }

    private boolean canWin(int seat, int tile, boolean claim) {
        var player = players[seat];
        var concealed = new ArrayList<>(player.hand);
        if (claim) concealed.add(tile);
        return ZungJungHandAnalyzer.complete(concealed, player.melds);
    }

    private ZungJungWinContext winningContext(int seat) {
        boolean self = phase == Phase.TURN;
        var method = self ? ZungJungWinContext.Method.SELF_DRAW
            : robbingKong ? ZungJungWinContext.Method.ROBBING_KONG : ZungJungWinContext.Method.DISCARD;
        var east = players[dealer()];
        boolean eastKong = east.melds.stream().anyMatch(Meld::closed);
        var opportunity = ZungJungWinContext.Opening.NONE;
        if (turn == dealer() && !robbingKong) {
            if (self && east.river.isEmpty() && !replacementDraw)
                opportunity = ZungJungWinContext.Opening.INITIAL_EAST_HAND;
            if (!self && east.river.size() == 1 && remaining() != 0)
                opportunity = ZungJungWinContext.Opening.EAST_FIRST_DISCARD;
        }
        return new ZungJungWinContext(method, seatWind(seat), self && remaining() == 0,
            !self && !robbingKong && remaining() == 0, self && replacementDraw, opportunity, eastKong);
    }

    private void finish(ZungJungSettlement.Win win) {
        result = new ZungJungSettlement(win);
        var deltas = result.deltas();
        for (int seat = 0; seat < 4; seat++) players[seat].points += deltas.get(seat);
        changePhase(handNumber == MATCH_HANDS ? Phase.MATCH_END : Phase.HAND_END);
    }

    private void changePhase(Phase next) {
        phase = next;
        decision++;
        Arrays.fill(replies, null);
        rebuildChoices();
    }

    private void rebuildChoices() {
        var offered = new ArrayList<List<ZungJungAction>>(4);
        for (int seat = 0; seat < 4; seat++) offered.add(physicalPhase()
            ? handling.actions(handlingHost, seat).stream().map(action -> new ZungJungAction(ZungJungAction.Type.valueOf(action.name()))).toList()
            : legalActions(seat));
        choices = List.copyOf(offered);
    }

    private List<ZungJungAction> legalActions(int seat) {
        if (phase == Phase.DRAW && seat == turn) return List.of(new ZungJungAction(DRAW));
        if (phase == Phase.TURN && seat == turn) return turnActions(players[seat]);
        if (phase == Phase.REACTION && seat != turn) return reactionActions(seat);
        return List.of();
    }

    private List<ZungJungAction> turnActions(Player player) {
        var legal = new ArrayList<ZungJungAction>();
        for (int tile : player.hand) legal.add(new ZungJungAction(DISCARD, tile));
        if (player.drawn < 0) return List.copyOf(legal);
        if (canWin(turn, player.drawn, false)) legal.add(new ZungJungAction(WIN, player.drawn));
        if (remaining() > 0) {
            for (int kind : player.hand.stream().map(Tile::kind).distinct().toList()) {
                var matching = matching(player, kind);
                if (matching.size() == 4) legal.add(new ZungJungAction(CONCEALED_KONG, matching));
            }
            for (var meld : player.melds) if (meld.type() == Meld.Type.TRIPLET) {
                var matching = matching(player, meld.kind());
                if (!matching.isEmpty()) legal.add(new ZungJungAction(ADDED_KONG, matching.get(0)));
            }
        }
        return List.copyOf(legal);
    }

    private List<ZungJungAction> reactionActions(int seat) {
        var legal = new ArrayList<ZungJungAction>();
        if (canWin(seat, claimTile, true)) legal.add(new ZungJungAction(WIN, claimTile));
        if (!robbingKong && remaining() > 0) {
            var player = players[seat];
            int kind = Tile.kind(claimTile);
            var same = matching(player, kind);
            if (same.size() >= 2) legal.add(new ZungJungAction(PUNG, same.subList(0, 2)));
            if (same.size() == 3) legal.add(new ZungJungAction(OPEN_KONG, same));
            if (seat == (turn + 1) % 4 && kind < 27) {
                int suit = kind / 9 * 9;
                for (int start = Math.max(suit, kind - 2); start <= Math.min(kind, suit + 6); start++) {
                    var used = new ArrayList<Integer>(2);
                    for (int need = start; need < start + 3; need++) if (need != kind) {
                        var copies = matching(player, need);
                        if (!copies.isEmpty()) used.add(copies.get(0));
                    }
                    if (used.size() == 2) legal.add(new ZungJungAction(CHOW, used));
                }
            }
        }
        if (!legal.isEmpty()) legal.add(new ZungJungAction(PASS));
        return List.copyOf(legal);
    }

    private static List<Integer> matching(Player player, int kind) {
        return player.hand.stream().filter(tile -> Tile.kind(tile) == kind).toList();
    }

    ZungJungReplayHand recordHand() {
        if (result == null) throw new IllegalStateException("Zung Jung hand has not settled");
        return new ZungJungReplayHand(handNumber, manual, deal, moves, result, points(),
            Arrays.stream(players).map(player -> player.melds.stream().anyMatch(meld -> !meld.closed())).toList());
    }
}
