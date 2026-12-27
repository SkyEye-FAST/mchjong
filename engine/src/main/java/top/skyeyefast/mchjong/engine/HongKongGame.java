package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import static top.skyeyefast.mchjong.engine.HongKongAction.Type.*;

/** Server-owned match. Seats are fixed indices in turn order. */
public final class HongKongGame {
    public enum Phase { SHUFFLE, BUILD_WALL, DEAL, DRAW, TURN, REACTION, HAND_END, MATCH_END }
    public enum Claim { DISCARD, ADDED_KONG, CONCEALED_KONG }

    public static final int MATCH_HANDS = 16;

    private final HongKongRules rules;
    private final List<Integer> stock;
    private final boolean manual;
    private final ManualHandling handling = new ManualHandling();
    private final Player[] players = new Player[4];
    private final HongKongAction[] replies = new HongKongAction[4];
    private final List<HongKongGameState.Move> moves = new ArrayList<>();
    private List<List<HongKongAction>> choices;
    private HongKongGameState.Deal deal;
    private List<HongKongWallLayout.Take> dealPlan;
    private HongKongWall wall;
    private HongKongSettlement result;
    private Phase phase;
    private int handNumber;
    private int turn;
    private long decision;
    private long revision = 1;
    private int claimTile = Tile.ABSENT;
    private Claim claim;
    private boolean replacement;
    private int consecutiveKongs;
    private boolean openingTurn;
    private boolean openingDiscard;
    private boolean eastDeclaredConcealedKong;
    private HongKongAction lastCall;
    private boolean dealingFlowers;
    private int flowerPassSeat;
    private int flowersToReplace;
    private int flowerOffer = Tile.ABSENT;

    private static final class Player {
        final List<Integer> hand = new ArrayList<>();
        final List<Meld> melds = new ArrayList<>();
        final List<HongKongDiscard> river = new ArrayList<>();
        final List<FlowerTile> flowers = new ArrayList<>();
        final BitSet missedWins = new BitSet(34);
        final BitSet passedPongs = new BitSet(34);
        final BitSet discardedKinds = new BitSet(34);
        int drawn = Tile.ABSENT;
        int dealtSeven = Tile.ABSENT;
        int offeredFlowerCount;
        int liableSeat = -1;
        int points;

        void beginDraw() {
            missedWins.clear();
            passedPongs.clear();
            discardedKinds.clear();
            dealtSeven = Tile.ABSENT;
        }
    }

    private final ManualHandling.Host handlingHost = new ManualHandling.Host() {
        @Override public ManualHandling.Stage stage() {
            return switch (phase) {
                case SHUFFLE -> ManualHandling.Stage.SHUFFLE;
                case BUILD_WALL -> ManualHandling.Stage.BUILD_WALL;
                case DEAL -> ManualHandling.Stage.DEAL;
                case DRAW -> remaining() > 0 && (!dealingFlowers || flowersToReplace > 0) ? ManualHandling.Stage.DRAW : ManualHandling.Stage.NONE;
                default -> ManualHandling.Stage.NONE;
            };
        }

        @Override public int seats() { return 4; }
        @Override public int dealer() { return HongKongGame.this.dealer(); }
        @Override public int turn() { return turn; }
        @Override public int packetSize(int packet) { return ManualHandling.thirteenTilePacketSize(packet); }
        @Override public void phase(ManualHandling.Stage stage) { changePhase(Phase.valueOf(stage.name())); }
        @Override public void shuffled() { wall = new HongKongWall(deal); }
        @Override public void opened() { /* The sealed dice become public when the deal starts. */ }
        @Override public void packet(int seat, int count) {
            int offset = ManualHandling.thirteenTilePacketOffset(handling.packetsTaken());
            dealPlan.subList(offset, offset + count).forEach(HongKongGame.this::take);
        }
        @Override public void dealt() { beginInitialFlowers(); }
        @Override public void draw() { drawNow(); }
        @Override public void next(int seat) { turn = (seat + 1) % 4; }
        @Override public void revised() { rebuildChoices(); }
    };

    public HongKongGame(long seed, HongKongRules rules) { this(seed, rules, rules.requiredTiles(), false); }

    public HongKongGame(long seed, HongKongRules rules, List<Integer> stock, boolean manual) {
        this(rules, stock, manual, 1, HongKongWall.shuffled(0, stock, seed, List.of(0, 0, 0, 0)));
    }

    /** Private physical placement for deterministic engine scenarios. */
    public HongKongGame(long seed, HongKongRules rules, List<Integer> physicalWall, HongKongOpening opening, boolean manual) {
        this(rules, rules.requiredTiles(), manual, 1,
            new HongKongGameState.Deal(opening, physicalWall, List.of(0, 0, 0, 0)));
    }

    private HongKongGame(HongKongRules rules, List<Integer> stock, boolean manual, int number, HongKongGameState.Deal deal) {
        this.rules = Objects.requireNonNull(rules);
        if (!rules.accepts(stock)) throw new IllegalArgumentException("Invalid Hong Kong stock");
        this.stock = List.copyOf(stock);
        this.manual = manual;
        handNumber = number;
        startHand(deal);
    }

    private void startHand(HongKongGameState.Deal nextDeal) {
        if (nextDeal.opening().dealer() != (handNumber - 1) % 4 || !rules.accepts(nextDeal.wall()))
            throw new IllegalArgumentException("Invalid Hong Kong sealed deal for this hand");
        deal = nextDeal;
        dealPlan = HongKongWallLayout.initialDeal(stock.size(), deal.opening());
        turn = dealer();
        result = null;
        claimTile = flowerOffer = Tile.ABSENT;
        claim = null;
        replacement = dealingFlowers = openingTurn = openingDiscard = eastDeclaredConcealedKong = false;
        consecutiveKongs = flowerPassSeat = flowersToReplace = 0;
        lastCall = null;
        moves.clear();
        handling.reset();
        for (int seat = 0; seat < 4; seat++) {
            players[seat] = new Player();
            players[seat].points = deal.startingPoints().get(seat);
        }
        wall = manual ? null : new HongKongWall(deal);
        if (manual) changePhase(Phase.SHUFFLE);
        else {
            dealPlan.forEach(this::take);
            beginInitialFlowers();
        }
    }

    private void take(HongKongWallLayout.Take take) {
        var player = players[take.seat()];
        int tile = wall.take(take.slot());
        player.hand.add(tile);
        if (take.seat() == dealer()) player.drawn = tile;
    }

    private void beginInitialFlowers() {
        if (!rules.flowers()) {
            beginFirstTurn();
            return;
        }
        dealingFlowers = true;
        advanceFlowerPass();
    }

    private void advanceFlowerPass() {
        // A replacement flower joins the next round of passes, after every other seat has had its turn.
        for (int checked = 0; checked < 4; checked++, flowerPassSeat = (flowerPassSeat + 1) % 4) {
            turn = (dealer() + flowerPassSeat) % 4;
            var player = players[turn];
            var flowers = player.hand.stream().filter(Tile::isFlower).toList();
            if (flowers.isEmpty()) continue;
            boolean dealtSeven = turn != dealer() && player.flowers.isEmpty() && flowers.size() == 7;
            flowersToReplace = flowers.size();
            for (int tile : flowers) {
                player.hand.remove(Integer.valueOf(tile));
                exposeFlower(player, tile);
                if (player.drawn == tile) player.drawn = Tile.ABSENT;
            }
            int flower = flowers.get(flowers.size() - 1);
            if (dealtSeven) {
                player.dealtSeven = flower;
                player.offeredFlowerCount = 7;
            } else if (player.flowers.size() >= 7 && player.flowers.size() > player.offeredFlowerCount) {
                offerFlower(player, flower, player.flowers.size());
            }
            replacement = true;
            changePhase(Phase.DRAW);
            return;
        }
        beginFirstTurn();
    }

    private void beginFirstTurn() {
        dealingFlowers = false;
        replacement = false;
        turn = dealer();
        openingTurn = true;
        for (var player : players) player.hand.sort(Tile.ORDER);
        changePhase(Phase.TURN);
    }

    private void drawInitialFlowerReplacement() {
        var player = players[turn];
        int tile = wall.draw(true);
        player.hand.add(tile);
        if (turn == dealer()) player.drawn = tile;
        flowersToReplace--;
        if (Tile.isFlower(tile)) {
            int count = player.flowers.size() + (int) player.hand.stream().filter(Tile::isFlower).count();
            if (count >= 7 && count > player.offeredFlowerCount) {
                offerFlower(player, tile, count);
                changePhase(Phase.DRAW);
                return;
            }
        }
        continueFlowerPass();
    }

    private void continueFlowerPass() {
        if (flowersToReplace > 0) {
            changePhase(Phase.DRAW);
            return;
        }
        flowerPassSeat = (flowerPassSeat + 1) % 4;
        advanceFlowerPass();
    }

    private static void exposeFlower(Player player, int tile) {
        player.flowers.add(Objects.requireNonNull(FlowerTile.of(tile)));
    }

    private void offerFlower(Player player, int tile, int count) {
        player.offeredFlowerCount = count;
        if (count == 8) player.dealtSeven = Tile.ABSENT;
        flowerOffer = tile;
    }

    public boolean nextHand() { return nextHand(TableSession.randomSeed()); }

    boolean nextHand(long wallSeed) {
        if (phase != Phase.HAND_END) return false;
        handNumber++;
        startHand(HongKongWall.shuffled((handNumber - 1) % 4, stock, wallSeed, points()));
        revision++;
        return true;
    }

    public HongKongGameState save() {
        return new HongKongGameState(HongKongGameState.FORMAT, 0L, rules, manual, stock, handNumber, decision, revision, deal, moves);
    }

    public static HongKongGame restore(HongKongGameState state) {
        var game = new HongKongGame(state.rules(), state.stock(), state.manual(), state.handNumber(), state.deal());
        state.moves().forEach(game::applyRecorded);
        if (state.decision() < game.decision || state.revision() < game.revision)
            throw new IllegalArgumentException("Invalid saved Hong Kong decision tokens");
        game.decision = state.decision() + 1;
        game.revision = state.revision() + 1;
        return game;
    }

    static HongKongGame replayHand(HongKongReplayHand hand, HongKongRules rules) {
        return new HongKongGame(rules, rules.requiredTiles(), hand.manual(), hand.number(), hand.deal());
    }

    void applyRecorded(HongKongGameState.Move move) {
        // Older recordings could end on the nondealer's original seven flowers during the deal.
        if (dealingFlowers && phase == Phase.DRAW && move.seat() == turn && flowerOffer == Tile.ABSENT
            && move.action().type() == FLOWER_WIN && move.action().tiles().get(0) == players[turn].dealtSeven) {
            moves.add(move);
            finishFlower(players[turn].dealtSeven);
            revision++;
            return;
        }
        int index = actions(move.seat()).indexOf(move.action());
        if (!act(move.seat(), decision, index)) throw new IllegalArgumentException("Hong Kong move was not issued");
    }

    public HongKongRules rules() { return rules; }
    public Phase phase() { return phase; }
    public long decision() { return decision; }
    public long revision() { return revision; }
    public int handNumber() { return handNumber; }
    public int dealer() { return deal.opening().dealer(); }
    public int turn() { return turn; }
    public int seatWind(int seat) { return Tile.EAST + Math.floorMod(seat - dealer(), 4); }
    public int prevailingWind() { return Tile.EAST + (handNumber - 1) / 4; }
    public boolean manual() { return manual; }
    public int remaining() { return wall == null ? stock.size() : wall.remaining(); }
    public int replacementsTaken() { return wall == null ? 0 : wall.replacementsTaken(); }
    public HongKongOpening opening() { return phase == Phase.SHUFFLE || phase == Phase.BUILD_WALL ? null : deal.opening(); }
    public int points(int seat) { return players[seat].points; }
    List<Integer> points() { return Arrays.stream(players).map(player -> player.points).toList(); }
    public int drawn(int seat) { return players[seat].drawn; }
    public List<Integer> hand(int seat) { return List.copyOf(players[seat].hand); }
    public List<Meld> melds(int seat) { return List.copyOf(players[seat].melds); }
    public List<HongKongDiscard> river(int seat) { return List.copyOf(players[seat].river); }
    public List<FlowerTile> flowers(int seat) { return List.copyOf(players[seat].flowers); }
    public HongKongSettlement result() { return result; }

    /** Pass the server-authorized seat, or -1 for a spectator. */
    public HongKongView view(int viewerSeat) { return HongKongView.project(this, viewerSeat, true, false); }
    HongKongView replayView() { return HongKongView.project(this, -1, false, true); }
    boolean physicalPhase() { return manual && handlingHost.stage() != ManualHandling.Stage.NONE; }
    boolean responded(int seat) { return replies[seat] != null; }
    int claimTile() { return claimTile; }
    Claim claim() { return claim; }
    boolean dealingFlowers() { return dealingFlowers; }
    int flowerOffer() { return flowerOffer; }

    List<Integer> publicWall() {
        if (wall == null) return Collections.nCopies(stock.size(), Tile.ABSENT);
        var tiles = wall.tiles();
        var visible = new ArrayList<Integer>(tiles.size());
        for (int slot = 0; slot < tiles.size(); slot++) {
            boolean built = phase != Phase.BUILD_WALL || (handling.builtWalls() & 1 << HongKongWallLayout.side(stock.size(), slot)) != 0;
            visible.add(built && tiles.get(slot) >= 0 ? Tile.HIDDEN : Tile.ABSENT);
        }
        return List.copyOf(visible);
    }

    ManualHandlingView handlingView() {
        if (!manual) return null;
        int count = 0;
        int slot = -1;
        if (phase == Phase.DEAL) {
            count = ManualHandling.thirteenTilePacketSize(handling.packetsTaken());
            slot = dealPlan.get(ManualHandling.thirteenTilePacketOffset(handling.packetsTaken())).slot();
        } else if (phase == Phase.DRAW && remaining() > 0 && (!dealingFlowers || flowersToReplace > 0)) {
            count = 1;
            slot = wall.nextSlot(replacement);
        }
        var opening = opening();
        return handling.view(slot, count, opening == null ? 0 : opening.firstDie(),
            opening == null ? 0 : opening.secondDie(), opening == null ? 0 : opening.thirdDie());
    }

    public List<HongKongAction> actions(int seat) { return responded(seat) ? List.of() : choices.get(seat); }

    /** Rejects stale tokens, duplicate responses and unissued indices before mutating the game. */
    public boolean act(int seat, long expectedDecision, int index) {
        if (seat < 0 || seat >= 4 || expectedDecision != decision || responded(seat)
            || index < 0 || index >= choices.get(seat).size()) return false;
        var action = choices.get(seat).get(index);
        moves.add(new HongKongGameState.Move(seat, action));
        if (phase == Phase.REACTION) {
            replies[seat] = action;
            if (responsesComplete()) resolve();
        } else if (action.type() == FLOWER_WIN) {
            finishFlower(action.tiles().get(0));
        } else if (phase == Phase.DRAW && action.type() == PASS) {
            if (dealingFlowers) {
                flowerOffer = Tile.ABSENT;
                continueFlowerPass();
            } else finish(null);
        } else if (physicalPhase()) {
            handling.act(handlingHost, seat, ManualHandling.Action.valueOf(action.type().name()));
        } else switch (action.type()) {
            case DRAW -> drawNow();
            case DISCARD -> discard(action.tiles().get(0));
            case WIN -> finish(ordinaryWin(seat, -1, drawn(seat)));
            case CONCEALED_KONG -> {
                claimTile = action.tiles().get(0);
                claim = Claim.CONCEALED_KONG;
                react();
            }
            case ADDED_KONG -> {
                claimTile = action.tiles().get(0);
                claim = Claim.ADDED_KONG;
                react();
            }
            default -> throw new IllegalStateException("Unexpected Hong Kong turn action");
        }
        revision++;
        return true;
    }

    private void discard(int tile) {
        var player = players[turn];
        if (choices.get(turn).stream().anyMatch(action -> action.type() == WIN))
            player.missedWins.set(Tile.kind(player.drawn));
        player.hand.remove(Integer.valueOf(tile));
        player.river.add(new HongKongDiscard(tile, false, tile == player.drawn));
        player.discardedKinds.set(Tile.kind(tile));
        player.drawn = Tile.ABSENT;
        lastCall = null;
        openingDiscard = openingTurn;
        openingTurn = false;
        claimTile = tile;
        claim = Claim.DISCARD;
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
        int kind = Tile.kind(claimTile);
        for (int distance = 1; distance < 4; distance++) {
            int seat = (turn + distance) % 4;
            var reply = replies[seat];
            if (reply == null) continue;
            var offered = choices.get(seat);
            if (reply.type() != WIN && offered.stream().anyMatch(action -> action.type() == WIN))
                players[seat].missedWins.set(kind);
            if (reply.type() != PUNG && offered.stream().anyMatch(action -> action.type() == PUNG))
                players[seat].passedPongs.set(kind);
            int candidate = switch (reply.type()) {
                case WIN -> 3;
                case PUNG, OPEN_KONG -> 2;
                case CHOW -> 1;
                default -> 0;
            };
            if (candidate > priority) { selected = seat; priority = candidate; }
        }
        if (priority == 3) {
            var win = ordinaryWin(selected, turn, claimTile);
            if (claim == Claim.DISCARD) markCalled();
            else {
                players[turn].hand.remove(Integer.valueOf(claimTile));
                players[turn].drawn = Tile.ABSENT;
            }
            players[selected].hand.add(claimTile);
            players[selected].hand.sort(Tile.ORDER);
            finish(win);
        } else if (claim == Claim.ADDED_KONG) {
            completeAddedKong();
        } else if (claim == Claim.CONCEALED_KONG) {
            completeConcealedKong();
        } else if (selected >= 0) {
            claim(selected, replies[selected]);
        } else if (remaining() == 0) {
            finish(null);
        } else {
            turn = (turn + 1) % 4;
            clearClaim();
            replacement = false;
            consecutiveKongs = 0;
            changePhase(Phase.DRAW);
        }
    }

    private void clearClaim() {
        claimTile = Tile.ABSENT;
        claim = null;
        openingDiscard = false;
    }

    private void markCalled() {
        var river = players[turn].river;
        int last = river.size() - 1;
        river.set(last, river.get(last).markCalled());
    }

    private void claim(int seat, HongKongAction action) {
        var player = players[seat];
        player.hand.removeAll(action.tiles());
        var tiles = new ArrayList<>(action.tiles());
        tiles.add(claimTile);
        tiles.sort(Tile.ORDER);
        var type = switch (action.type()) {
            case CHOW -> Meld.Type.SEQUENCE;
            case PUNG -> Meld.Type.TRIPLET;
            case OPEN_KONG -> Meld.Type.OPEN_QUAD;
            default -> throw new IllegalStateException("Not a Hong Kong meld claim");
        };
        if (HongKongClaimRules.createsLiability(player.melds, action.type(), Tile.kind(claimTile))) player.liableSeat = turn;
        player.melds.add(new Meld(type, tiles, turn, claimTile));
        player.dealtSeven = Tile.ABSENT;
        markCalled();
        turn = seat;
        clearClaim();
        consecutiveKongs = 0;
        if (type == Meld.Type.OPEN_QUAD) supplementKong();
        else {
            lastCall = action;
            changePhase(Phase.TURN);
        }
    }

    private void completeConcealedKong() {
        var player = players[turn];
        var tiles = matching(player, Tile.kind(claimTile));
        player.hand.removeAll(tiles);
        player.melds.add(new Meld(Meld.Type.CONCEALED_QUAD, tiles, turn, Tile.ABSENT));
        if (turn == dealer()) eastDeclaredConcealedKong = true;
        supplementKong();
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
            supplementKong();
            return;
        }
        throw new IllegalStateException("Hong Kong added kong has no original pung");
    }

    private void supplementKong() {
        players[turn].drawn = Tile.ABSENT;
        openingTurn = false;
        clearClaim();
        consecutiveKongs++;
        replacement = true;
        if (manual) changePhase(Phase.DRAW);
        else drawNow();
    }

    private void drawNow() {
        boolean decliningFlower = flowerOffer >= 0;
        flowerOffer = Tile.ABSENT;
        if (dealingFlowers) {
            if (flowersToReplace > 0) drawInitialFlowerReplacement();
            else continueFlowerPass();
            return;
        }
        var player = players[turn];
        player.beginDraw();
        if (decliningFlower) consecutiveKongs = 0;
        int tile = wall.draw(replacement);
        if (Tile.isFlower(tile)) {
            exposeFlower(player, tile);
            if (player.flowers.size() >= 7) offerFlower(player, tile, player.flowers.size());
            if (remaining() == 0 && flowerOffer == Tile.ABSENT) {
                finish(null);
                return;
            }
            replacement = true;
            if (flowerOffer == Tile.ABSENT) {
                consecutiveKongs = 0;
                if (!manual) {
                    drawNow();
                    return;
                }
            }
            changePhase(Phase.DRAW);
            return;
        }
        replacement = false;
        player.drawn = tile;
        player.hand.add(tile);
        player.hand.sort(Tile.ORDER);
        changePhase(Phase.TURN);
    }

    private void finishFlower(int tile) {
        var player = players[turn];
        boolean deferred = flowerOffer == Tile.ABSENT;
        if (dealingFlowers) {
            var hiddenFlowers = player.hand.stream().filter(Tile::isFlower).toList();
            player.hand.removeAll(hiddenFlowers);
            hiddenFlowers.forEach(flower -> exposeFlower(player, flower));
            if (!player.hand.contains(player.drawn)) player.drawn = Tile.ABSENT;
        }
        var context = new HongKongWinContext(HongKongWinContext.Method.SELF_DRAW, seatWind(turn), prevailingWind(),
            true, !deferred && !dealingFlowers && remaining() == 0, consecutiveKongs,
            HongKongWinContext.Opening.NONE, eastDeclaredConcealedKong);
        var score = Objects.requireNonNull(HongKongHandAnalyzer.scoreFlowerWin(player.flowers, context));
        int solePayer = consecutiveKongs > 0 ? -1 : player.liableSeat;
        finish(new HongKongSettlement.Win(turn, -1, solePayer, tile, context, score));
    }

    private HongKongSettlement.Win ordinaryWin(int winner, int supplier, int tile) {
        var context = winningContext(winner);
        int solePayer = supplier >= 0 ? supplier : consecutiveKongs > 0 ? -1 : players[winner].liableSeat;
        return new HongKongSettlement.Win(winner, supplier, solePayer, tile, context, ordinaryScore(winner, tile, context));
    }

    private HongKongHandScore ordinaryScore(int seat, int tile, HongKongWinContext context) {
        var player = players[seat];
        var concealed = new ArrayList<>(player.hand);
        if (context.method() != HongKongWinContext.Method.SELF_DRAW) concealed.add(tile);
        return HongKongHandAnalyzer.score(concealed, player.melds, tile, context, player.flowers);
    }

    private boolean canWin(int seat, int tile) {
        if (phase == Phase.REACTION && players[seat].missedWins.get(Tile.kind(tile))) return false;
        var score = ordinaryScore(seat, tile, winningContext(seat));
        return score != null && score.meetsMinimum();
    }

    private HongKongWinContext winningContext(int seat) {
        boolean self = phase == Phase.TURN;
        var method = self ? HongKongWinContext.Method.SELF_DRAW : switch (claim) {
            case DISCARD -> HongKongWinContext.Method.DISCARD;
            case ADDED_KONG -> HongKongWinContext.Method.ROB_ADDED_KONG;
            case CONCEALED_KONG -> HongKongWinContext.Method.ROB_CONCEALED_KONG;
        };
        var opening = self && openingTurn ? HongKongWinContext.Opening.INITIAL_EAST_HAND
            : !self && openingDiscard && claim == Claim.DISCARD ? HongKongWinContext.Opening.EAST_FIRST_DISCARD
            : HongKongWinContext.Opening.NONE;
        return new HongKongWinContext(method, seatWind(seat), prevailingWind(), rules.flowers(), self && remaining() == 0,
            self ? consecutiveKongs : 0, opening, eastDeclaredConcealedKong);
    }

    private void finish(HongKongSettlement.Win win) {
        result = new HongKongSettlement(win);
        flowerOffer = Tile.ABSENT;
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
        var offered = new ArrayList<List<HongKongAction>>(4);
        for (int seat = 0; seat < 4; seat++) offered.add(legalActions(seat));
        choices = List.copyOf(offered);
    }

    private List<HongKongAction> legalActions(int seat) {
        if (phase == Phase.DRAW && seat == turn) {
            int flower = dealingFlowers || flowerOffer >= 0 ? flowerOffer : players[seat].dealtSeven;
            var advance = remaining() == 0 || dealingFlowers && flowersToReplace == 0 ? PASS : DRAW;
            if (flower >= 0) return List.of(new HongKongAction(FLOWER_WIN, flower), new HongKongAction(advance));
            return List.of(new HongKongAction(advance));
        }
        if (physicalPhase()) return handling.actions(handlingHost, seat).stream()
            .map(action -> new HongKongAction(HongKongAction.Type.valueOf(action.name()))).toList();
        if (phase == Phase.TURN && seat == turn) return turnActions(players[seat]);
        if (phase == Phase.REACTION && seat != turn) return reactionActions(seat);
        return List.of();
    }

    private List<HongKongAction> turnActions(Player player) {
        var legal = new ArrayList<HongKongAction>();
        for (int tile : player.hand)
            if (lastCall == null || HongKongClaimRules.legalDiscard(lastCall, tile)) legal.add(new HongKongAction(DISCARD, tile));
        if (player.drawn < 0) return List.copyOf(legal);
        if (canWin(turn, player.drawn)) legal.add(new HongKongAction(WIN, player.drawn));
        if (remaining() > 0) {
            for (int kind : player.hand.stream().map(Tile::kind).distinct().toList()) {
                var matching = matching(player, kind);
                if (matching.size() == 4) legal.add(new HongKongAction(CONCEALED_KONG, matching));
            }
            for (var meld : player.melds) if (meld.type() == Meld.Type.TRIPLET) {
                var matching = matching(player, meld.kind());
                if (!matching.isEmpty()) legal.add(new HongKongAction(ADDED_KONG, matching.get(0)));
            }
        }
        return List.copyOf(legal);
    }

    private List<HongKongAction> reactionActions(int seat) {
        var legal = new ArrayList<HongKongAction>();
        if (canWin(seat, claimTile)) legal.add(new HongKongAction(WIN, claimTile));
        if (claim == Claim.DISCARD && remaining() > 0) {
            var player = players[seat];
            int kind = Tile.kind(claimTile);
            var same = matching(player, kind);
            if (same.size() >= 2) offerCall(legal, player, new HongKongAction(PUNG, same.subList(0, 2)), kind);
            if (same.size() == 3) offerCall(legal, player, new HongKongAction(OPEN_KONG, same), kind);
            if (seat == (turn + 1) % 4 && kind < 27) {
                int suit = kind / 9 * 9;
                for (int start = Math.max(suit, kind - 2); start <= Math.min(kind, suit + 6); start++) {
                    var used = new ArrayList<Integer>(2);
                    for (int need = start; need < start + 3; need++) if (need != kind) {
                        var copies = matching(player, need);
                        if (!copies.isEmpty()) used.add(copies.get(0));
                    }
                    if (used.size() == 2) offerCall(legal, player, new HongKongAction(CHOW, used), kind);
                }
            }
        }
        if (!legal.isEmpty()) legal.add(new HongKongAction(PASS));
        return List.copyOf(legal);
    }

    private static void offerCall(List<HongKongAction> legal, Player player, HongKongAction action, int kind) {
        if (HongKongClaimRules.createsLiability(player.melds, action.type(), kind)
            && (player.missedWins.get(kind) || player.discardedKinds.get(kind)
                || action.type() != CHOW && player.passedPongs.get(kind))) return;
        if (action.type() == OPEN_KONG || player.hand.stream().anyMatch(tile -> !action.tiles().contains(tile)
            && HongKongClaimRules.legalDiscard(action, tile))) legal.add(action);
    }

    private static List<Integer> matching(Player player, int kind) {
        return player.hand.stream().filter(tile -> Tile.kind(tile) == kind).toList();
    }

    HongKongReplayHand recordHand() {
        if (result == null) throw new IllegalStateException("Hong Kong hand has not settled");
        return new HongKongReplayHand(handNumber, manual, deal, moves, result, points(),
            Arrays.stream(players).map(player -> player.melds.stream().anyMatch(meld -> !meld.closed())).toList());
    }
}
