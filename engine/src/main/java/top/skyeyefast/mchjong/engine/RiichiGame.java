package top.skyeyefast.mchjong.engine;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static top.skyeyefast.mchjong.engine.RiichiAction.Type.*;

/** One already-started Riichi match. The owning session provides room authority. */
public final class RiichiGame {
    private static final long WALL_SEED_STEP = 0x9e3779b97f4a7c15L;
    public static final int DEAL_TICKS = 56;
    public static final int AUTO_ACTION_TICKS = 12;
    public static final int SETTLEMENT_TICKS = 10 * 20;
    public enum Phase { SHUFFLE, BUILD_WALL, DEAL, DRAW, TURN, REACTION, HAND_END, MATCH_END }

    final RiichiSession session;
    final RiichiRules rules;
    final UUID tableId;
    final long seed;
    final boolean manual;
    final List<Integer> suppliedTiles;
    final TimeControl timeControl;
    final PlayerHandVisibility playerHandVisibility;
    final boolean openHands;
    private final UUID unarchivedMatchId = UUID.randomUUID();
    int handNumber;
    int age;
    RiichiPlayerState[] players = new RiichiPlayerState[4];
    Phase phase;
    int dealer;
    int initialDealer;
    int round;
    int honba;
    int riichiSticks;
    int turn;
    Wall wall;
    int lastTile = Tile.ABSENT;
    int lastFrom = -1;
    RiichiAction pending;
    boolean uninterrupted = true;
    boolean fourKanAbort;
    boolean dealerRepeats;
    boolean drawResult;
    boolean abortResult;
    boolean[] exposed = new boolean[4];
    int[] replies = {-1, -1, -1, -1};
    List<List<RiichiAction>> options = new ArrayList<>();
    List<RiichiView.Win> wins = new ArrayList<>();
    long presentedDecision = -1;
    int presentedSeats;
    long skippedDecision = -1;
    int skippedSeats;
    String result = "playing";
    List<Integer> deltas = new ArrayList<>(Collections.nCopies(4, 0));
    List<Double> finalScores = new ArrayList<>();
    List<Double> finalUma = new ArrayList<>();
    List<Integer> finalRanks = new ArrayList<>();
    ReplayMatch replay;
    ReplayRecorder recorder;
    int[] moveTicks = new int[4];
    int[] reserveTicks = new int[4];
    ManualHandling handling = new ManualHandling();

    public RiichiGameState save() { return RiichiGameState.of(this); }

    RiichiGame(RiichiSession session) {
        this.session = Objects.requireNonNull(session);
        rules = session.rules;
        tableId = session.tableId;
        seed = session.seed;
        manual = session.manual;
        suppliedTiles = List.copyOf(session.suppliedTiles);
        timeControl = session.timeControl;
        playerHandVisibility = session.playerHandVisibility;
        openHands = session.openHands;
        for (int i = 0; i < 4; i++) {
            players[i] = new RiichiPlayerState(session.participants[i]);
            players[i].points = rules.startingPoints();
            options.add(List.of());
        }
    }

    public Phase phase() { return phase; }
    public RiichiRules rules() { return rules; }
    public int points(int seat) { return players[seat].points; }
    public int riichiSticks() { return riichiSticks; }
    public UUID tableId() { return tableId; }
    public long decision() { return session.decision; }
    public long revision() { return session.revision; }
    public String externalBotId(int seat) { return session.externalBotId(seat); }
    public boolean equipped() { return session.equipped(); }

    /** Snapshot one active bot choice without disclosing other players' draws. */
    public BotPosition botPosition(int seat, UUID sessionId) {
        String botId = externalBotId(seat);
        return botId == null ? null : botPosition(seat, botId, sessionId);
    }

    /** Returns the seated human's current position with a match-scoped advice session ID, if recorded. */
    public BotPosition advicePosition(UUID actor) {
        int seat = advisingSeat(actor);
        if (seat < 0 || age <= 0) return null;
        UUID match = replay == null ? unarchivedMatchId : replay.id();
        UUID adviceSession = UUID.nameUUIDFromBytes((match + "/advice/" + actor).getBytes(StandardCharsets.UTF_8));
        return botPosition(seat, "", adviceSession);
    }

    /** Whether the otherwise available position is still in its initial presentation delay. */
    public boolean adviceWaiting(UUID actor) {
        return age <= 0 && advisingSeat(actor) >= 0;
    }

    private int advisingSeat(UUID actor) {
        int seat = session.viewerSeat(actor);
        return seat >= 0 && !players[seat].member.bot && recordsBotPosition() && !actions(seat).isEmpty() ? seat : -1;
    }

    private boolean recordsBotPosition() {
        return recorder != null && !manual && session.exitVote == null && !session.paused()
            && (phase == Phase.TURN || phase == Phase.REACTION);
    }

    private BotPosition botPosition(int seat, String botId, UUID sessionId) {
        if (age <= 0 || !recordsBotPosition()) return null;
        var legal = actions(seat);
        if (legal.isEmpty()) return null;
        RiichiPlayerState player = players[seat];
        var pons = player.melds.stream().filter(meld -> meld.type() == Meld.Type.TRIPLET)
            .map(meld -> new BotPosition.Pon("PON", meld.tiles())).toList();
        return new BotPosition(1, botId, rules.preset(), tableId, sessionId,
            handNumber, seat, rules.players(), session.decision,
            recorder.botOpening(seat), recorder.botEvents(seat), legal,
            phase == Phase.REACTION ? new BotPosition.Focus(lastFrom, lastTile) : null,
            player.drawn < 0 ? null : player.drawn, pons);
    }

    public boolean actBot(int seat, long expectedDecision, int actionIndex) {
        if (externalBotId(seat) == null || !externalActionReady()) return false;
        boolean accepted = act(players[seat].member.id, expectedDecision, actionIndex);
        if (accepted && session.debug.paceMillis > 0) session.recordPacedAction();
        return accepted;
    }

    public boolean externalActionReady() {
        return session.debug.paceMillis == 0 || session.pacedActionReady(age);
    }
    void finishReplay() {
        if (recorder == null) return;
        if (replay == null) { recorder = null; return; }
        var completed = recorder.finish(this);
        replay = replay.append(completed, phase == Phase.MATCH_END);
        session.archiveQueue.removeIf(match -> match.id().equals(replay.id()));
        session.archiveQueue.add(replay);
        recorder = null;
    }

    int settlementSkippedSeats() { return skippedDecision == session.decision ? skippedSeats : 0; }

    int settlementTicks() {
        if (phase != Phase.HAND_END && phase != Phase.MATCH_END) return 0;
        int handTicks = handResultTicks();
        if (phase == Phase.HAND_END) return Math.max(0, handTicks - age);
        int standingsStart = ScoreAnnouncements.maximumTicks(wins);
        if (age < standingsStart) return SETTLEMENT_TICKS + Math.max(1, handTicks - age);
        return Math.max(0, session.debug.resultTicks(SETTLEMENT_TICKS) - (age - standingsStart));
    }

    private int handResultTicks() {
        return session.debug.resultTicks(ScoreAnnouncements.maximumTicks(wins));
    }

    private boolean presentationComplete() {
        if (wins.isEmpty()) return true;
        if (!session.hasSeatedHuman() && (session.botOnlyMatch() || session.debug.unattended)) return true;
        if (presentedDecision != session.decision) return false;
        for (int seat = 0; seat < rules.players(); seat++) {
            var player = players[seat];
            if (!player.member.bot && player.member.presence == PlayerPresence.SEATED && (presentedSeats & (1 << seat)) == 0) return false;
        }
        return true;
    }

    private boolean settlementSkipped() {
        for (int seat = 0; seat < rules.players(); seat++) {
            var player = players[seat];
            if (player.member.id != null && !player.member.bot && (skippedSeats & (1 << seat)) == 0) return false;
        }
        return true;
    }
    public boolean configureAutoPlay(UUID actor, long expectedDecision, RiichiAutoPlay.Option option, boolean enabled) {
        int seat = session.seatOf(actor);
        if (manual || seat < 0 || players[seat].member.bot || session.exitVote != null || expectedDecision != session.decision
            || option == RiichiAutoPlay.Option.KITA && !rules.sanma()
            || players[seat].autoPlay.enabled(option) == enabled) return false;
        if (option == RiichiAutoPlay.Option.SORT && !enabled) {
            var player = players[seat];
            player.hand.sort(Tile.ORDER);
            if (player.drawn >= 0 && player.hand.remove(Integer.valueOf(player.drawn))) player.hand.add(player.drawn);
        }
        players[seat].autoPlay = players[seat].autoPlay.with(option, enabled);
        // Other responders retain their decision token and remaining time.
        session.revision++;
        return true;
    }

    public boolean reorderHand(UUID actor, long expectedDecision, int source, int target, boolean after) {
        int seat = session.seatOf(actor);
        if (seat < 0 || players[seat].member.bot || manual || players[seat].autoPlay.sort()
            || session.exitVote != null || expectedDecision != session.decision || source == target
            || !players[seat].hand.contains(source) || !players[seat].hand.contains(target)) return false;
        var hand = players[seat].hand;
        hand.remove(Integer.valueOf(source));
        hand.add(hand.indexOf(target) + (after ? 1 : 0), source);
        session.revision++;
        return true;
    }

    void rebindPlayers() {
        for (int seat = 0; seat < 4; seat++) players[seat].member = session.participants[seat];
    }

    List<RiichiAction> actions(int seat) {
        if (seat < 0 || seat >= rules.players() || players[seat].member.id == null || session.exitVote != null) return List.of();
        if (ManualHandling.active(phase)) return handling.actions(this, seat);
        if (phase == Phase.HAND_END || phase == Phase.MATCH_END) {
            if (players[seat].member.bot) return List.of();
            var actions = new ArrayList<RiichiAction>();
            if (manual && !players[seat].member.ready) actions.add(new RiichiAction(NEXT));
            actions.add(new RiichiAction(SKIP_SETTLEMENT));
            if (!wins.isEmpty() && age < ScoreAnnouncements.maximumTicks(wins)) actions.add(new RiichiAction(SETTLEMENT_DONE));
            return List.copyOf(actions);
        }
        if (phase == Phase.REACTION && replies[seat] >= 0) return List.of();
        return options.get(seat);
    }

    /**
     * Applies an issued action for a room member and returns whether it was accepted.
     * Stale tokens and unavailable indices return false without changing state; repeated settlement
     * acknowledgements may return true without a change. The caller checks mount and request authority.
     */
    public boolean act(UUID actor, long expectedDecision, int actionIndex) {
        int seat = session.seatOf(actor);
        if (seat < 0 || expectedDecision != session.decision) return false;
        var legal = actions(seat);
        if (actionIndex < 0 || actionIndex >= legal.size()) return false;
        RiichiAction action = legal.get(actionIndex);
        if (ManualHandling.active(phase)) {
            handling.act(this, seat, action);
            return true;
        }
        if (phase == Phase.HAND_END || phase == Phase.MATCH_END) {
            if (action.type() == SKIP_SETTLEMENT) {
                if (skippedDecision == session.decision && (skippedSeats & (1 << seat)) != 0) return false;
                if (skippedDecision != session.decision) {
                    skippedDecision = session.decision;
                    skippedSeats = 0;
                }
                skippedSeats |= 1 << seat;
                if (settlementSkipped()) advanceSettlement();
                else session.revision++;
            }
            else if (action.type() == SETTLEMENT_DONE) {
                if (presentedDecision != session.decision) {
                    presentedDecision = session.decision;
                    presentedSeats = 0;
                }
                if ((presentedSeats & (1 << seat)) == 0) {
                    presentedSeats |= 1 << seat;
                    session.revision++;
                }
            }
            else {
                players[seat].member.ready = true;
                session.revision++;
            }
            return true;
        }
        if (recorder != null) recorder.decision(seat, legal, actionIndex);
        if (phase == Phase.REACTION) {
            // Publish each response without invalidating the other seats' outstanding choices.
            replies[seat] = actionIndex;
            if (action.type() != RON && legal.stream().anyMatch(a -> a.type() == RON)) {
                players[seat].temporaryFuriten = true;
                if (players[seat].riichi) players[seat].riichiFuriten = true;
            }
            session.revision++;
            if (reactionsReady()) resolveReactions();
            return true;
        }
        switch (action.type()) {
            case DISCARD, RIICHI -> discard(seat, action);
            case TSUMO -> RiichiSettlement.win(this, List.of(seat), -1, players[seat].drawn);
            case CLOSED_KAN, ADDED_KAN, NUKI -> {
                pending = action;
                lastTile = action.type() == CLOSED_KAN && action.tiles().contains(players[seat].drawn)
                    ? players[seat].drawn : action.tiles().get(0);
                lastFrom = seat;
                if (recorder != null) recorder.declare(this, seat, action);
                beginReactions();
            }
            case ABORT_NINE -> RiichiSettlement.abort(this, "nine_terminals");
            default -> throw new IllegalStateException("Invalid turn action");
        }
        return true;
    }

    private void finishSettlement() {
        if (phase == Phase.MATCH_END) {
            session.returnToLobby(!session.botOnlyMatch());
        } else {
            if (!dealerRepeats) { dealer = next(dealer); round++; }
            honba = drawResult || dealerRepeats ? honba + 1 : 0;
            startHand();
        }
    }

    private void advanceSettlement() {
        if (phase == Phase.MATCH_END && age < ScoreAnnouncements.maximumTicks(wins)) {
            beginFinalStandings();
        } else finishSettlement();
    }

    private void beginFinalStandings() {
        age = ScoreAnnouncements.maximumTicks(wins);
        for (RiichiPlayerState player : players) player.member.ready = false;
        session.decision++;
        session.revision++;
    }

    void startMatch() {
        initialDealer = dealer = 0;
        round = honba = riichiSticks = 0;
        for (RiichiPlayerState player : players) player.points = rules.startingPoints();
        long now = System.currentTimeMillis();
        replay = new ReplayMatch(UUID.randomUUID(), tableId, now, now,
            Arrays.stream(players).limit(rules.players()).map(player -> new ReplayMatch.Participant(
                player.member.id, ReplayMatch.recordedName(player.member.name), player.member.bot)).toList(),
            MahjongVariant.RIICHI, false, new RiichiReplay(rules, initialDealer, RedFives.of(suppliedTiles), List.of()));
        startHand();
    }

    void startHand() {
        session.resetAutomation();
        for (RiichiPlayerState player : players) player.resetHand();
        handNumber++;
        recorder = null;
        uninterrupted = true;
        fourKanAbort = false;
        lastTile = Tile.ABSENT;
        lastFrom = -1;
        pending = null;
        wins.clear(); finalScores.clear(); finalUma.clear(); finalRanks.clear();
        Arrays.fill(reserveTicks, timeControl.reserveSeconds() * 20);
        exposed = new boolean[4];
        deltas = new ArrayList<>(Collections.nCopies(4, 0));
        result = "playing";
        if (manual) { handling.begin(this); return; }
        createWall();
        // Deal three groups of four tiles and then one tile to each player.
        for (int packet = 0; packet < 3; packet++) for (int offset = 0; offset < rules.players(); offset++) {
            for (int i = 0; i < 4; i++) players[(dealer + offset) % rules.players()].hand.add(wall.draw());
        }
        for (int offset = 0; offset < rules.players(); offset++) players[(dealer + offset) % rules.players()].hand.add(wall.draw());
        recorder = replay == null && !session.hasExternalBot() ? null : new ReplayRecorder(this);
        draw(dealer, false, false);
        // Give the initial wall/deal presentation time before a training opponent acts.
        // This is not an animation-driven game state: explicit legal actions still work.
        age = -DEAL_TICKS;
    }

    void createWall() {
        if (!equipped()) throw new IllegalStateException("Cannot deal without a physical set");
        wall = new Wall(rules, session.debug.wallSeed(wallSeed(handNumber), handNumber - 1), dealer, suppliedTiles, !manual);
        session.rigWall(wall, dealer);
    }

    long wallSeed(int hand) { return seed + WALL_SEED_STEP * hand; }

    int next(int seat) { return (seat + 1) % rules.players(); }
    int wind(int seat) { return Math.floorMod(seat - dealer, rules.players()); }
    int kanCount() { return Arrays.stream(players).mapToInt(p -> (int) p.melds.stream().filter(Meld::quad).count()).sum(); }

    void newDecision(Phase nextPhase) {
        phase = nextPhase;
        age = 0;
        Arrays.fill(moveTicks, timeControl.moveSeconds() * 20);
        session.matchPhaseChanged(phase);
        Arrays.fill(replies, -1);
        for (int i = 0; i < 4; i++) options.set(i, List.of());
    }

    void draw(int seat, boolean replacement, boolean kan) {
        if ((!replacement && wall.remaining() == 0) || (replacement && !wall.canReplace())) {
            RiichiSettlement.exhaustive(this);
            return;
        }
        turn = seat;
        if (manual) {
            handling.replacement = replacement;
            handling.kan = kan;
            newDecision(Phase.DRAW);
            return;
        }
        drawNow(seat, replacement, kan);
    }

    void drawNow(int seat, boolean replacement, boolean kan) {
        turn = seat;
        RiichiPlayerState player = players[seat];
        if (rules.drawsClearFuriten()) player.temporaryFuriten = false;
        player.drawn = replacement ? wall.replace() : wall.draw();
        player.hand.add(player.drawn);
        if (recorder != null) recorder.draw(seat, player.drawn);
        player.lastDraw = !replacement && wall.remaining() == 0;
        player.rinshan = replacement;
        player.afterKan = kan;
        player.canDeclare = true;
        newDecision(Phase.TURN);
        options.set(seat, LegalActions.onTurn(this, seat));
    }

    private void discard(int seat, RiichiAction action) {
        RiichiPlayerState player = players[seat];
        int tile = action.tiles().get(0);
        boolean declare = action.type() == RIICHI;
        if (!player.hand.remove(Integer.valueOf(tile))) throw new IllegalStateException("Missing discarded tile");
        boolean sideways = declare || player.nextDiscardSideways;
        player.river.add(new RiichiDiscard(tile, sideways, false, tile == player.drawn));
        if (recorder != null) recorder.discard(seat, tile, tile == player.drawn, declare);
        player.nextDiscardSideways = false;
        player.pendingRiichi = declare;
        if (declare) player.doubleRiichi = player.firstTurn && uninterrupted;
        if (player.riichi) player.ippatsu = false;
        player.firstTurn = false;
        // A reverse-order call is not the player's next draw turn. Passing ron
        // and then calling pon must not clear temporary furiten prematurely.
        if (player.drawn >= 0) player.temporaryFuriten = false;
        player.forbiddenDiscards.clear();
        player.drawn = Tile.ABSENT;
        wall.revealPending();
        if (recorder != null) recorder.dora(this);
        lastTile = tile;
        lastFrom = seat;
        pending = null;
        beginReactions();
    }

    void beginReactions() {
        newDecision(Phase.REACTION);
        for (int i = 0; i < rules.players(); i++) if (i != lastFrom) {
            options.set(i, LegalActions.onReaction(this, i));
            if ((rules.yakulessFuriten() || rules.minHan() > 1) && (pending == null || pending.type() == ADDED_KAN
                || pending.type() == NUKI && rules.robNorthWithoutKokushi())
                && options.get(i).stream().noneMatch(action -> action.type() == RON)
                && RiichiHandAnalyzer.waits(players[i].hand, players[i].melds).contains(Tile.kind(lastTile))) {
                players[i].temporaryFuriten = true;
                if (players[i].riichi) players[i].riichiFuriten = true;
            }
        }
        // The built-in bot takes a legal ron before publishing call-only choices,
        // so a lower-priority call cannot hold up the settlement.
        for (int i = 0; i < rules.players(); i++) if (session.debug.paceMillis == 0
            && players[i].member.bot && players[i].member.externalBotId == null) {
            int ron = indexOf(options.get(i), RON);
            if (ron >= 0) {
                act(players[i].member.id, session.decision, ron);
                if (phase != Phase.REACTION) return;
            }
        }
        if (allReplied()) resolveReactions();
    }

    private boolean reactionsReady() {
        boolean ronChosen = false;
        for (int i = 0; i < rules.players(); i++) if (replies[i] >= 0
            && options.get(i).get(replies[i]).type() == RON) ronChosen = true;
        if (!ronChosen) return allReplied();
        for (int i = 0; i < rules.players(); i++) if (replies[i] < 0
            && indexOf(options.get(i), RON) >= 0) return false;
        return true;
    }

    private boolean allReplied() {
        for (int i = 0; i < rules.players(); i++) if (!options.get(i).isEmpty() && replies[i] < 0) return false;
        return true;
    }

    private void resolveReactions() {
        List<Integer> winners = new ArrayList<>();
        int caller = -1;
        RiichiAction call = null;
        for (int offset = 1; offset < rules.players(); offset++) {
            int seat = (lastFrom + offset) % rules.players();
            if (replies[seat] < 0) continue;
            RiichiAction choice = options.get(seat).get(replies[seat]);
            if (choice.type() == RON) winners.add(seat);
            if (choice.type() == CHI || choice.type() == PON || choice.type() == OPEN_KAN) {
                if (call == null || call.type() == CHI && choice.type() != CHI) { call = choice; caller = seat; }
            }
        }
        if (!winners.isEmpty()) {
            if (rules.tripleRonDraw() && winners.size() == 3) RiichiSettlement.abort(this, "triple_ron");
            else RiichiSettlement.win(this, rules.headBump() ? List.of(winners.get(0)) : winners, lastFrom, lastTile);
            return;
        }
        if (pending != null) { completeDeclaration(); return; }
        RiichiPlayerState source = players[lastFrom];
        if (source.pendingRiichi) {
            source.pendingRiichi = false;
            source.riichi = true;
            source.ippatsu = rules.ippatsu();
            source.points -= 1000;
            riichiSticks++;
            if (recorder != null) recorder.riichi(lastFrom);
        }
        if (rules.abortiveDraws()) {
            if (fourKanAbort) { RiichiSettlement.abort(this, "four_kans"); return; }
            if (!rules.sanma() && Arrays.stream(players).allMatch(p -> p.riichi)) {
                RiichiSettlement.abort(this, "four_riichi"); return;
            }
            if (!rules.sanma() && uninterrupted && Arrays.stream(players).allMatch(p -> p.river.size() == 1)) {
                int kind = Tile.kind(players[0].river.get(0).tile());
                if (kind >= Tile.EAST && kind <= Tile.NORTH && Arrays.stream(players)
                    .allMatch(p -> Tile.kind(p.river.get(0).tile()) == kind)) {
                    RiichiSettlement.abort(this, "four_winds"); return;
                }
            }
        }
        if (call != null) { completeCall(caller, call); return; }
        draw(next(lastFrom), false, false);
    }

    private void interrupt() {
        uninterrupted = false;
        for (RiichiPlayerState player : players) { player.ippatsu = false; player.firstTurn = false; }
    }

    private void completeCall(int seat, RiichiAction action) {
        RiichiPlayerState player = players[seat];
        if (rules.callsClearFuriten()) player.temporaryFuriten = false;
        RiichiPlayerState source = players[lastFrom];
        RiichiDiscard discarded = source.river.get(source.river.size() - 1);
        source.river.set(source.river.size() - 1, discarded.markCalled());
        if (discarded.riichi()) source.nextDiscardSideways = true;
        var tiles = new ArrayList<>(action.tiles());
        for (int tile : tiles) if (!player.hand.remove(Integer.valueOf(tile))) throw new IllegalStateException("Missing called tile");
        tiles.add(lastTile);
        tiles.sort(Tile.ORDER);
        Meld.Type type = switch (action.type()) {
            case CHI -> Meld.Type.SEQUENCE;
            case PON -> Meld.Type.TRIPLET;
            case OPEN_KAN -> Meld.Type.OPEN_QUAD;
            default -> throw new IllegalStateException("Not a call");
        };
        player.melds.add(new Meld(type, tiles, lastFrom, lastTile));
        if (recorder != null) recorder.call(seat, player.melds.get(player.melds.size() - 1));
        recordPao(seat, lastFrom, type == Meld.Type.OPEN_QUAD);
        interrupt();
        turn = seat;
        if (action.type() == OPEN_KAN) { completeKan(seat, false); return; }
        player.drawn = Tile.ABSENT;
        player.rinshan = player.afterKan = player.lastDraw = player.canDeclare = false;
        player.forbiddenDiscards.addAll(LegalActions.forbiddenAfterCall(action, lastTile));
        newDecision(Phase.TURN);
        options.set(seat, LegalActions.onTurn(this, seat));
    }

    private void completeDeclaration() {
        int seat = lastFrom;
        RiichiPlayerState player = players[seat];
        RiichiAction action = pending;
        pending = null;
        if (recorder != null) recorder.confirmDeclaration();
        interrupt();
        if (action.type() == NUKI) {
            int tile = action.tiles().get(0);
            player.hand.remove(Integer.valueOf(tile));
            player.norths.add(tile);
            draw(seat, true, false);
            return;
        }
        if (action.type() == CLOSED_KAN) {
            player.hand.removeAll(action.tiles());
            player.melds.add(new Meld(Meld.Type.CONCEALED_QUAD, action.tiles(), seat, Tile.ABSENT));
        } else {
            int tile = action.tiles().get(0);
            player.hand.remove(Integer.valueOf(tile));
            for (int i = 0; i < player.melds.size(); i++) {
                Meld meld = player.melds.get(i);
                if (meld.type() == Meld.Type.TRIPLET && meld.kind() == Tile.kind(tile)) {
                    var tiles = new ArrayList<>(meld.tiles());
                    tiles.add(tile);
                    player.melds.set(i, new Meld(Meld.Type.ADDED_QUAD, tiles, meld.fromSeat(), meld.calledTile()));
                    break;
                }
            }
        }
        completeKan(seat, action.type() == CLOSED_KAN);
    }

    private void completeKan(int seat, boolean closed) {
        wall.revealPending();
        if (rules.kanDora()) {
            if (closed || !rules.delayedOpenKanDora()) wall.reveal();
            else wall.pendingIndicators++;
        }
        if (recorder != null) recorder.dora(this);
        fourKanAbort = rules.abortiveDraws() && kanCount() == 4 && Arrays.stream(players).filter(p -> p.melds.stream().anyMatch(Meld::quad)).count() > 1;
        draw(seat, true, true);
    }

    private void recordPao(int seat, int from, boolean openKan) {
        RiichiPlayerState player = players[seat];
        long dragons = player.melds.stream().filter(m -> m.kind() >= Tile.WHITE).count();
        long winds = player.melds.stream().filter(m -> m.kind() >= Tile.EAST && m.kind() <= Tile.NORTH).count();
        if (dragons == 3 && player.dragonPao < 0) player.dragonPao = from;
        if (winds == 4 && player.windPao < 0) player.windPao = from;
        if (openKan && rules.suukantsuPao() && player.melds.stream().filter(Meld::quad).count() == 4) player.kanPao = from;
    }

    /** Server-owned automation and timeouts, paced independently from client animations. */
    public void tick() {
        if (!session.tickRoom()) return;
        age++;
        if (age <= 0) return;
        if (phase == Phase.HAND_END || phase == Phase.MATCH_END) {
            int handTicks = handResultTicks();
            int normalHandTicks = ScoreAnnouncements.maximumTicks(wins);
            // Completion can shorten the fallback, but always leaves a server-timed reading tail.
            if (session.debug.resultDelayMillis == 0 && !wins.isEmpty()
                && age < handTicks - SETTLEMENT_TICKS && presentationComplete()) {
                age = handTicks - SETTLEMENT_TICKS;
                session.revision++;
            }
            if (phase == Phase.MATCH_END && (age == normalHandTicks || age < normalHandTicks && age >= handTicks))
                beginFinalStandings();
            else if (settlementTicks() == 0) advanceSettlement();
            else if (age % 20 == 0) session.revision++;
            return;
        }
        long token = session.decision;
        // Charge every eligible seat before processing any response, including bot responses.
        // Otherwise a bot acting first would grant all humans a free tick.
        for (int seat = 0; seat < rules.players(); seat++) if (clockActive(seat)) {
            var remaining = new TimeControl.Clock(moveTicks[seat], reserveTicks[seat], true).after(50);
            moveTicks[seat] = remaining.moveTicks();
            reserveTicks[seat] = remaining.reserveTicks();
        }
        if (age >= session.debug.actionTicks()) {
            for (int seat = 0; seat < rules.players(); seat++) {
                RiichiPlayerState player = players[seat];
                if (player.member.id == null || player.member.bot || session.debug.autoplay) continue;
                var legal = actions(seat);
                int index;
                if (player.member.presence == PlayerPresence.DISCONNECTED) {
                    index = disconnectedAction(phase, player.drawn, legal);
                } else {
                    RiichiAutoPlay preference = manual ? RiichiAutoPlay.DEFAULT : player.autoPlay;
                    index = manual && phase == Phase.DRAW && player.riichi ? indexOf(legal, DRAW)
                        : preference.action(manual ? MatchAutomation.DEFAULT : session.automation.get(seat), phase, player.riichi, player.drawn, legal);
                }
                if (index >= 0) {
                    if (session.debug.paceMillis > 0 && !session.pacedActionReady(age)) continue;
                    if (session.debug.paceMillis > 0) session.recordPacedAction();
                    act(player.member.id, token, index);
                    return;
                }
            }
        }
        for (int seat = 0; seat < rules.players() && session.decision == token; seat++) {
            if (!clockActive(seat)) continue;
            if (moveTicks[seat] + reserveTicks[seat] > 0) continue;
            var legal = actions(seat);
            int index = ManualHandling.active(phase) ? disconnectedAction(phase, players[seat].drawn, legal)
                : indexOf(legal, phase == Phase.REACTION ? PASS : DISCARD);
            if (phase == Phase.TURN) for (int i = 0; i < legal.size(); i++) {
                if (legal.get(i).type() == DISCARD && legal.get(i).tiles().get(0) == players[seat].drawn) index = i;
            }
            if (index >= 0) act(players[seat].member.id, token, index);
        }
        if ((phase == Phase.TURN || phase == Phase.REACTION || session.manualTimeout && ManualHandling.active(phase))
            && (age == 1 || age % 10 == 0)) session.revision++;
        if (session.decision == token && (session.debug.paceMillis == 0 && !session.debug.autoplay
            ? age % AUTO_ACTION_TICKS == 0 : session.pacedActionReady(age))) {
            for (int seat = 0; seat < rules.players(); seat++) if (session.builtInAction(seat)) {
                var legal = actions(seat);
                if (!legal.isEmpty()) {
                    var member = players[seat].member;
                    int choice = TrainingBot.choose(view(member.id), member.botDifficulty);
                    if (choice < 0) continue;
                    session.recordPacedAction();
                    act(member.id, token, choice);
                    return;
                }
            }
        }
    }
    boolean clockActive(int seat) {
        return age >= 0 && session.humanClockActive(seat) && session.hasSeatedHuman()
            && players[seat].member.presence != PlayerPresence.DISCONNECTED
            && (phase == Phase.TURN || phase == Phase.REACTION || session.manualTimeout && ManualHandling.active(phase))
            && !actions(seat).isEmpty();
    }

    static int disconnectedAction(Phase phase, int drawn, List<RiichiAction> legal) {
        int win = indexOf(legal, phase == Phase.REACTION ? RON : TSUMO);
        if (win >= 0) return win;
        if (phase == Phase.REACTION) return indexOf(legal, PASS);
        if (phase == Phase.TURN) {
            for (int i = 0; i < legal.size(); i++) {
                RiichiAction action = legal.get(i);
                if (action.type() == DISCARD && action.tiles().get(0) == drawn) return i;
            }
            int discard = indexOf(legal, DISCARD);
            if (discard >= 0) return discard;
        }
        return ManualHandling.active(phase) || phase == Phase.HAND_END || phase == Phase.MATCH_END
            ? legal.isEmpty() ? -1 : 0 : -1;
    }

    static int indexOf(List<RiichiAction> actions, RiichiAction.Type type) {
        for (int i = 0; i < actions.size(); i++) if (actions.get(i).type() == type) return i;
        return -1;
    }

    /** Projects the member's private view, or a hidden-hand spectator view for an unknown UUID; the caller authorizes access. */
    public RiichiView view(UUID authorizedViewer) {
        return RiichiView.project(this, session.seatOf(authorizedViewer), SpectatorHandVisibility.HIDDEN);
    }

    public RiichiView spectatorView(SpectatorHandVisibility visibility) {
        return RiichiView.project(this, -1, Objects.requireNonNull(visibility));
    }

    /** Checks private match invariants, never network input. */
    public void validate() { RiichiGameState.validate(this); }
}
