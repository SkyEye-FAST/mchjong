package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static top.skyeyefast.mchjong.engine.ZungJungAction.Type.*;

/** Zung Jung match progression and hand acknowledgements. TableSession owns room authority. */
public final class ZungJungSession extends TableSession {
    private static final int SETTLEMENT_TICKS = 200;
    private static final int MAX_AGE = 14_400;

    private ZungJungGame game;
    private List<Integer> stock = List.of();
    private int confirmed;
    private TimeControl timeControl = TimeControl.DEFAULT;
    private final List<TimeControl.Clock> clocks = new ArrayList<>();
    private int age;
    private boolean manualTimeout;
    private ReplayMatch replay;
    private final List<ReplayMatch> archiveQueue = new ArrayList<>();

    public ZungJungSession(UUID tableId, long seed) {
        super(tableId, ZungJungDefinition.ZUNG_JUNG, 4, seed);
    }

    /** Starts with a private, server-prepared roster in seat order. */
    public static ZungJungSession start(UUID tableId, List<TableParticipant> participants, long seed, List<Integer> stock) {
        var roster = roster(participants);
        var session = new ZungJungSession(tableId, seed);
        for (int seat = 0; seat < 4; seat++) session.participants[seat] = Participant.restore(roster.get(seat));
        session.hostId = roster.stream().filter(player -> !player.bot()).map(TableParticipant::id).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("A positioned Zung Jung room requires a human host"));
        for (var participant : session.participants) if (participant.bot) participant.presence = PlayerPresence.SEATED;
        session.seating.positioned(4);
        session.configureEquipment(false, stock);
        session.startMatch();
        return session;
    }

    @Override protected long matchDecision() { return game == null ? decision : game.decision(); }
    @Override public boolean equipped() { return ZungJungWall.validStock(stock); }
    @Override public List<Integer> requiredTiles() { return ZungJungWall.STOCK; }
    @Override public int paymentBalance(int seat) { return startingPaymentBalance() + (game == null ? 0 : game.points(seat)); }
    @Override public TimeControl timeControl() { return timeControl; }
    @Override public boolean manualTimeout() { return manualTimeout; }

    @Override public boolean configureManualTimeout(UUID actor, long expectedDecision, boolean enabled) {
        if (!manual || manualTimeout == enabled || !lobby() || exitVote != null || !isHost(actor) || expectedDecision != decision)
            return false;
        manualTimeout = enabled;
        resetReadiness();
        changed(true);
        return true;
    }

    @Override public boolean configureClock(UUID actor, TimeControl control) {
        if (!lobby() || exitVote != null || !isHost(actor)) return false;
        timeControl = Objects.requireNonNull(control);
        resetReadiness();
        changed(true);
        return true;
    }

    @Override public boolean configureEquipment(boolean manual, List<Integer> tiles) {
        Objects.requireNonNull(tiles);
        if (!lobby() || exitVote != null) return false;
        if (!tiles.isEmpty() && !ZungJungWall.validStock(tiles))
            throw new IllegalArgumentException("A Zung Jung table requires all 136 physical tiles");
        if (this.manual == manual && stock.equals(tiles)) return false;
        if (this.manual != manual) {
            seating = new RoomSeating();
            timeControl = manual ? TimeControl.MANUAL : TimeControl.DEFAULT;
            manualTimeout = false;
        }
        this.manual = manual;
        stock = List.copyOf(tiles);
        resetReadiness();
        changed(true);
        return true;
    }

    @Override protected void startMatch() {
        if (!equipped()) throw new IllegalStateException("Cannot start Zung Jung without its complete stock");
        var roster = roster(participants());
        game = new ZungJungGame(debug.wallSeed(seed, 0), stock, manual);
        long now = System.currentTimeMillis();
        replay = new ReplayMatch(UUID.randomUUID(), tableId, now, now, recordedRoster(roster),
            variant(), false, new ZungJungReplay(List.of()));
        resetDecision(true);
        confirmed = 0;
        lifecycle = Lifecycle.PLAYING;
        renewIncarnation();
    }

    @Override protected void clearMatch() {
        game = null;
        replay = null;
        confirmed = 0;
        clocks.clear();
        age = 0;
    }

    @Override public boolean act(UUID actor, UUID expectedTable, UUID expectedIncarnation, long decision, int actionIndex) {
        if (game == null || paused() || exitVote != null) return false;
        int seat = authorize(actor, expectedTable, expectedIncarnation, decision, game.decision());
        return seat >= 0 && apply(seat, decision, actionIndex);
    }

    private boolean apply(int seat, long decision, int index) {
        if (!game.act(seat, decision, index)) return false;
        if (game.decision() != decision) resetDecision(false);
        if (game.result() != null) {
            boolean complete = game.phase() == ZungJungGame.Phase.MATCH_END;
            replay = replay.append(game.recordHand(), complete);
            archiveQueue.removeIf(match -> match.id().equals(replay.id()));
            archiveQueue.add(replay);
            if (complete) lifecycle = Lifecycle.FINISHED;
            else if (!botOnlyMatch())
                for (int bot = 0; bot < 4; bot++) if (participants[bot].bot) confirmed |= 1 << bot;
        }
        changed(false);
        return true;
    }

    @Override public boolean confirmNextHand(UUID actor, UUID expectedTable, UUID expectedIncarnation, long decision) {
        if (game == null || paused() || exitVote != null || game.phase() != ZungJungGame.Phase.HAND_END) return false;
        int seat = authorize(actor, expectedTable, expectedIncarnation, decision, game.decision());
        if (seat < 0 || (confirmed & 1 << seat) != 0) return false;
        confirmed |= 1 << seat;
        if (confirmed == 15) nextHand();
        changed(false);
        return true;
    }

    @Override public void tick() {
        if (!tickRoom()) return;
        if (game == null) { tickLobbyBots(); return; }
        if (lifecycle == Lifecycle.FINISHED && !automatedMatchResult()) return;
        age = Math.min(MAX_AGE, age + 1);
        if (lifecycle == Lifecycle.FINISHED) { tickFinishedMatch(age, SETTLEMENT_TICKS); return; }
        if (game.phase() == ZungJungGame.Phase.HAND_END) {
            if (age >= debug.resultTicks(SETTLEMENT_TICKS)) { nextHand(); changed(false); }
            else if (age % 10 == 0) changed(false);
            return;
        }
        tickTurns(List.of(0, 1, 2, 3), clocks, () -> age, game::actions, this::clockActive,
            action -> action.type() == PASS || manual && game.physicalPhase(),
            action -> action.type() == DISCARD ? action.tiles().get(0) : Tile.ABSENT,
            game::drawn, this::automaticAction, seat -> ZungJungBot.choose(game.view(seat)),
            (seat, index) -> apply(seat, game.decision(), index));
    }

    private int automaticAction(int seat) {
        if (age < AUTO_ACTION_TICKS) return -1;
        var actions = game.actions(seat);
        if (manual) {
            if (participants[seat].presence != PlayerPresence.DISCONNECTED) return -1;
            if (game.physicalPhase()) return 0;
            int discard = -1;
            for (int index = 0; index < actions.size(); index++) {
                var action = actions.get(index);
                if (action.type() == WIN || action.type() == PASS) return index;
                if (action.type() == DISCARD && (discard < 0 || action.tiles().get(0) == game.drawn(seat))) discard = index;
            }
            return discard;
        }
        if (actions.size() == 1 && actions.get(0).type() == DRAW) return 0;
        if (participants[seat].bot) return -1;
        var preference = automation.get(seat);
        for (int index = 0; index < actions.size(); index++) if (actions.get(index).type() == WIN)
            return preference.win() ? index : -1;
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            if (action.type() == PASS && preference.noCalls() || action.type() == DISCARD && preference.discard()
                && action.tiles().get(0) == game.drawn(seat)) return index;
        }
        return -1;
    }

    private boolean clockActive(int seat) {
        return humanClockActive(seat) && (!manual || participants[seat].presence != PlayerPresence.DISCONNECTED)
            && (game.phase() == ZungJungGame.Phase.TURN || game.phase() == ZungJungGame.Phase.REACTION
                || manualTimeout && game.physicalPhase())
            && !game.actions(seat).isEmpty();
    }

    private void resetDecision(boolean newHand) {
        if (newHand) resetAutomation();
        age = 0;
        for (int seat = 0; seat < 4; seat++) {
            int reserve = newHand ? timeControl.reserveSeconds() * 20 : clocks.get(seat).reserveTicks();
            var clock = new TimeControl.Clock(timeControl.moveSeconds() * 20, reserve, false);
            if (clocks.size() <= seat) clocks.add(clock);
            else clocks.set(seat, clock);
        }
    }

    private void nextHand() {
        if (!game.nextHand(debug.wallSeed(seed + ZungJungGame.WALL_SEED_STEP * game.handNumber(), game.handNumber())))
            throw new IllegalStateException("Cannot advance Zung Jung hand");
        confirmed = 0;
        resetDecision(true);
    }

    @Override protected boolean allowsBots() { return worldPolicy.allowBots(); }

    @Override protected void addBotChoices(List<RoomAction> actions, int target, Participant member) {
        if (!member.bot) actions.add(new RoomAction(RoomAction.Type.SET_BOT, List.of(target, 0)));
    }

    @Override protected void setBotChoice(int target, int choice) {
        if (choice != 0) throw new IllegalArgumentException("Unknown Zung Jung bot");
        setBot(target, BotDifficulty.EASY);
    }

    @Override public void configureWorld(WorldPolicy policy) {
        boolean botsChanged = worldPolicy.allowBots() != policy.allowBots();
        super.configureWorld(policy);
        if (lobby() && !policy.allowBots()) {
            boolean removed = false;
            for (int seat = 0; seat < 4; seat++) if (participants[seat].bot) {
                participants[seat] = new Participant();
                removed = true;
            }
            if (removed) {
                seating = new RoomSeating();
                resetReadiness();
                botsChanged = true;
            }
        }
        if (botsChanged) changed(lobby());
    }

    @Override protected boolean canReturnToLobby(int seat) { return seat == host(); }
    @Override public List<ReplayMatch> pendingReplays() { return List.copyOf(archiveQueue); }
    @Override public void acknowledgeReplay(UUID id) { archiveQueue.removeIf(match -> match.id().equals(id)); }

    /** An absent player receives a spectator projection. */
    public View view(UUID recipient) {
        if (game == null) return null;
        var visibleClocks = new ArrayList<TimeControl.Clock>(4);
        for (int seat = 0; seat < 4; seat++) {
            var clock = clocks.get(seat);
            visibleClocks.add(new TimeControl.Clock(clock.moveTicks(), clock.reserveTicks(), clockActive(seat)));
        }
        boolean blocked = paused() || exitVote != null;
        return new View(tableId, incarnation, revision, participants(), seated(), confirmed, blocked, visibleClocks,
            game.phase() == ZungJungGame.Phase.HAND_END ? Math.max(0, debug.resultTicks(SETTLEMENT_TICKS) - age) : 0,
            ZungJungView.project(game, viewerSeat(recipient), !blocked, false));
    }

    public State save() {
        return new State(State.FORMAT, saveRoom(), stock, confirmed, timeControl, clocks, age, manualTimeout,
            game == null ? null : game.save(), replay, archiveQueue);
    }

    public static ZungJungSession restore(State state) {
        ReplayCodec.validateHistory(state.room().tableId(), ZungJungDefinition.ZUNG_JUNG, state.replay(), state.archiveQueue());
        var session = new ZungJungSession(state.room().tableId(), state.room().seed());
        session.restoreRoom(state.room());
        session.stock = state.stock();
        session.confirmed = state.confirmed();
        session.timeControl = state.timeControl();
        session.clocks.addAll(state.clocks());
        session.age = state.age();
        session.manualTimeout = state.manualTimeout();
        session.replay = state.replay();
        session.archiveQueue.addAll(state.archiveQueue());
        if (state.game() != null) {
            session.game = ZungJungGame.restore(state.game());
            session.validateMatch();
        }
        return session;
    }

    private void validateMatch() {
        boolean ended = game.result() != null;
        boolean complete = game.phase() == ZungJungGame.Phase.MATCH_END;
        var hands = replay.payload(ZungJungReplay.class).hands();
        int earlier = game.handNumber() - 1;
        if (hands.size() != earlier + (ended ? 1 : 0))
            throw new IllegalArgumentException("Zung Jung table and replay hand counts disagree");
        var startingPoints = earlier == 0 ? List.of(0, 0, 0, 0) : hands.get(earlier - 1).finalPoints();
        if (replay.complete() != complete
            || (lifecycle == Lifecycle.FINISHED) != complete
            || confirmed != 0 && game.phase() != ZungJungGame.Phase.HAND_END
            || !replay.participants().equals(recordedRoster(roster(participants())))
            || !hands.isEmpty() && hands.get(0).manual() != manual
            || !game.save().deal().startingPoints().equals(startingPoints)
            || ended && !hands.get(earlier).equals(game.recordHand()))
            throw new IllegalArgumentException("Zung Jung table and replay histories disagree");
    }

    public record State(int format, TableSession.State room, List<Integer> stock, int confirmed,
                        TimeControl timeControl, List<TimeControl.Clock> clocks, int age, boolean manualTimeout,
                        ZungJungGameState game, ReplayMatch replay, List<ReplayMatch> archiveQueue) {
        public static final int FORMAT = 1;

        public State {
            Objects.requireNonNull(room);
            Objects.requireNonNull(timeControl);
            stock = List.copyOf(stock);
            clocks = List.copyOf(clocks);
            archiveQueue = List.copyOf(archiveQueue);
            boolean active = game != null;
            if (format != FORMAT || room.variant() != ZungJungDefinition.ZUNG_JUNG || room.capacity() != 4
                || confirmed < 0 || confirmed >= 15 || age < 0 || age > MAX_AGE || clocks.size() != (active ? 4 : 0)
                || clocks.stream().anyMatch(clock -> clock.active() || clock.moveTicks() < 0 || clock.reserveTicks() < 0
                    || clock.moveTicks() > timeControl.moveSeconds() * 20 || clock.reserveTicks() > timeControl.reserveSeconds() * 20)
                || manualTimeout && !room.manual() || !stock.isEmpty() && !ZungJungWall.validStock(stock)
                || (room.lifecycle() == Lifecycle.LOBBY) == active || (replay != null) != active
                || active && (game.manual() != room.manual() || !game.stock().equals(stock))
                || !active && (age != 0 || confirmed != 0))
                throw new IllegalArgumentException("Invalid Zung Jung table save");
        }
    }

    public record View(UUID tableId, UUID incarnation, long revision, List<TableParticipant> participants,
                       int seated, int confirmed, boolean paused, List<TimeControl.Clock> clocks, int settlementTicks,
                       ZungJungView game) {
        public View {
            Objects.requireNonNull(tableId);
            Objects.requireNonNull(incarnation);
            Objects.requireNonNull(game);
            participants = roster(participants);
            clocks = List.copyOf(clocks);
            if (revision < 1 || seated < 0 || seated > 15 || confirmed < 0 || confirmed >= 15
                || confirmed != 0 && game.phase() != ZungJungGame.Phase.HAND_END || game.viewerSeat() == -2
                || game.viewerSeat() >= 0 && (seated & 1 << game.viewerSeat()) == 0
                || paused && !game.actions().isEmpty() || clocks.size() != 4 || settlementTicks < 0
                || settlementTicks > SETTLEMENT_TICKS || clocks.stream().anyMatch(clock -> clock.moveTicks() < 0
                    || clock.reserveTicks() < 0 || paused && clock.active()))
                throw new IllegalArgumentException("Invalid Zung Jung table view");
        }

        public boolean canConfirmNextHand() {
            return !paused && game.viewerSeat() >= 0 && game.phase() == ZungJungGame.Phase.HAND_END
                && (confirmed & 1 << game.viewerSeat()) == 0;
        }
    }

    private static List<TableParticipant> roster(List<TableParticipant> participants) {
        var copy = List.copyOf(participants);
        var identities = new HashSet<UUID>();
        if (copy.size() != 4 || copy.stream().anyMatch(player -> player.id() == null || player.entityBot()
            || player.externalBotId() != null || player.bot() && player.difficulty() != BotDifficulty.EASY
            || !identities.add(player.id())))
            throw new IllegalArgumentException("A Zung Jung match requires four distinct participants in seat order");
        return copy;
    }

    private static List<ReplayMatch.Participant> recordedRoster(List<TableParticipant> roster) {
        return roster.stream().map(player -> new ReplayMatch.Participant(player.id(), ReplayMatch.recordedName(player.name()), player.bot())).toList();
    }
}
