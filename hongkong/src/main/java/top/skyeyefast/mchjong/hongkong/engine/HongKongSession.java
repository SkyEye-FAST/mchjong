package top.skyeyefast.mchjong.hongkong.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.BotDifficulty;
import top.skyeyefast.mchjong.engine.PlayerPresence;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.RoomAction;
import top.skyeyefast.mchjong.engine.TableParticipant;
import top.skyeyefast.mchjong.engine.TableRules;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.WorldPolicy;

import static top.skyeyefast.mchjong.hongkong.engine.HongKongAction.Type.*;

/** Hong Kong match progression and hand acknowledgements. TableSession owns room authority. */
public final class HongKongSession extends TableSession {
    private static final int SETTLEMENT_TICKS = 200;
    private static final int MAX_AGE = 14_400;

    private HongKongGame game;
    private HongKongRules rules;
    private List<Integer> stock = List.of();
    private int confirmed;
    private TimeControl timeControl = TimeControl.DEFAULT;
    private final List<TimeControl.Clock> clocks = new ArrayList<>();
    private int age;
    private boolean manualTimeout;
    private ReplayMatch replay;
    private final List<ReplayMatch> archiveQueue = new ArrayList<>();

    public HongKongSession(UUID tableId, long seed) {
        this(tableId, seed, HongKongRules.DEFAULT);
    }

    HongKongSession(UUID tableId, long seed, HongKongRules rules) {
        super(tableId, HongKongDefinition.HONG_KONG, 4, seed);
        this.rules = Objects.requireNonNull(rules);
    }

    public HongKongRules rules() { return rules; }

    @Override protected long matchDecision() { return game == null ? decision() : game.decision(); }
    @Override public boolean equipped() { return rules.accepts(stock); }
    @Override public List<Integer> requiredTiles() { return rules.requiredTiles(); }

    @Override public boolean configureRules(UUID actor, long token, TableRules proposal) {
        if (!lobby() || exitVote != null || !isHost(actor) || token != decision()
            || !(proposal instanceof HongKongRules proposed) || rules.equals(proposed)) return false;
        rules = proposed;
        resetReadiness();
        changed(true);
        return true;
    }

    @Override public int paymentBalance(int seat) { return startingPaymentBalance() + (game == null ? 0 : game.points(seat)); }
    @Override public TimeControl timeControl() { return timeControl; }
    @Override public boolean manualTimeout() { return manualTimeout; }

    @Override public boolean configureManualTimeout(UUID actor, long expectedDecision, boolean enabled) {
        if (!manual || manualTimeout == enabled || !lobby() || exitVote != null || !isHost(actor) || expectedDecision != decision())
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
        if (!tiles.isEmpty() && !HongKongRules.validStock(tiles))
            throw new IllegalArgumentException("A Hong Kong table requires an undecorated 136- or 144-tile stock");
        if (this.manual == manual && stock.equals(tiles)) return false;
        if (this.manual != manual) {
            resetSeating();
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
        if (!equipped()) throw new IllegalStateException("Cannot start Hong Kong without its complete stock");
        var roster = roster(participants());
        game = new HongKongGame(debug.wallSeed(seed, 0), rules, stock, manual);
        long now = System.currentTimeMillis();
        replay = new ReplayMatch(UUID.randomUUID(), tableId(), now, now, recordedRoster(roster),
            variant(), false, new HongKongReplay(rules, List.of()));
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
            boolean complete = game.phase() == HongKongGame.Phase.MATCH_END;
            replay = replay.append(game.recordHand(), complete);
            archiveQueue.removeIf(match -> match.id().equals(replay.id()));
            archiveQueue.add(replay);
            if (complete) lifecycle = Lifecycle.FINISHED;
            else if (!botOnlyMatch())
                for (int bot = 0; bot < 4; bot++) if (isBot(bot)) confirmed |= 1 << bot;
        }
        changed(false);
        return true;
    }

    @Override public boolean confirmNextHand(UUID actor, UUID expectedTable, UUID expectedIncarnation, long decision) {
        if (game == null || paused() || exitVote != null || game.phase() != HongKongGame.Phase.HAND_END) return false;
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
        if (game.phase() == HongKongGame.Phase.HAND_END) {
            if (age >= debug.resultTicks(SETTLEMENT_TICKS)) { nextHand(); changed(false); }
            else if (age % 10 == 0) changed(false);
            return;
        }
        tickTurns(List.of(0, 1, 2, 3), clocks, () -> age, game::actions, this::clockActive,
            action -> action.type() == PASS || action.type() == DRAW || manual && game.physicalPhase() && action.type() != FLOWER_WIN,
            action -> action.type() == DISCARD ? action.tiles().get(0) : Tile.ABSENT,
            game::drawn, this::automaticAction, seat -> HongKongBot.choose(game.view(seat)),
            (seat, index) -> apply(seat, game.decision(), index));
    }

    private int automaticAction(int seat) {
        if (age < AUTO_ACTION_TICKS) return -1;
        var actions = game.actions(seat);
        if (manual) {
            if (presence(seat) != PlayerPresence.DISCONNECTED) return -1;
            if (game.physicalPhase()) return 0;
            int discard = -1;
            for (int index = 0; index < actions.size(); index++) {
                var action = actions.get(index);
                if (action.type() == WIN || action.type() == FLOWER_WIN || action.type() == PASS) return index;
                if (action.type() == DISCARD && (discard < 0 || action.tiles().get(0) == game.drawn(seat))) discard = index;
            }
            return discard;
        }
        if (actions.size() == 1 && actions.get(0).type() == DRAW) return 0;
        if (isBot(seat)) return -1;
        var preference = automation(seat);
        for (int index = 0; index < actions.size(); index++) {
            var type = actions.get(index).type();
            if (type == WIN || type == FLOWER_WIN) return preference.win() ? index : -1;
        }
        for (int index = 0; index < actions.size(); index++) {
            var action = actions.get(index);
            if (action.type() == PASS && preference.noCalls() || action.type() == DISCARD && preference.discard()
                && action.tiles().get(0) == game.drawn(seat)) return index;
        }
        return -1;
    }

    private boolean clockActive(int seat) {
        return humanClockActive(seat) && (!manual || presence(seat) != PlayerPresence.DISCONNECTED)
            && (game.phase() == HongKongGame.Phase.TURN || game.phase() == HongKongGame.Phase.REACTION
                || (!manual || manualTimeout) && game.phase() == HongKongGame.Phase.DRAW && game.actions(seat).size() > 1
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
        if (!game.nextHand(debug.wallSeed(seed + HongKongGame.WALL_SEED_STEP * game.handNumber(), game.handNumber())))
            throw new IllegalStateException("Cannot advance Hong Kong hand");
        confirmed = 0;
        resetDecision(true);
    }

    @Override protected boolean allowsBots() { return worldPolicy.allowBots(); }

    @Override protected void addBotChoices(List<RoomAction> actions, int target, Participant member) {
        if (!isBot(target)) actions.add(new RoomAction(RoomAction.Type.SET_BOT, List.of(target, 0)));
    }

    @Override protected void setBotChoice(int target, int choice) {
        if (choice != 0) throw new IllegalArgumentException("Unknown Hong Kong bot");
        setBot(target, BotDifficulty.EASY);
    }

    @Override public void configureWorld(WorldPolicy policy) {
        boolean botsChanged = worldPolicy.allowBots() != policy.allowBots();
        super.configureWorld(policy);
        if (lobby() && !policy.allowBots()) {
            boolean removed = false;
            for (int seat = 0; seat < 4; seat++) if (isBot(seat)) {
                removeMember(seat);
                removed = true;
            }
            if (removed) {
                resetSeating();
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
        return new View(tableId(), incarnation(), revision(), participants(), seated(), confirmed, blocked, visibleClocks,
            game.phase() == HongKongGame.Phase.HAND_END ? Math.max(0, debug.resultTicks(SETTLEMENT_TICKS) - age) : 0,
            HongKongView.project(game, viewerSeat(recipient), !blocked, false));
    }

    public State save() {
        return new State(State.FORMAT, saveRoom(), rules, stock, confirmed, timeControl, clocks, age, manualTimeout,
            game == null ? null : game.save(), replay, archiveQueue);
    }

    public static HongKongSession restore(State state) {
        ReplayCodec.validateHistory(state.room().tableId(), HongKongDefinition.HONG_KONG, state.replay(), state.archiveQueue());
        var session = new HongKongSession(state.room().tableId(), state.room().seed());
        session.restoreRoom(state.room());
        session.rules = state.rules();
        session.stock = state.stock();
        session.confirmed = state.confirmed();
        session.timeControl = state.timeControl();
        session.clocks.addAll(state.clocks());
        session.age = state.age();
        session.manualTimeout = state.manualTimeout();
        session.replay = state.replay();
        session.archiveQueue.addAll(state.archiveQueue());
        if (state.game() != null) {
            session.game = HongKongGame.restore(state.game());
            session.validateMatch();
        }
        return session;
    }

    private void validateMatch() {
        boolean ended = game.result() != null;
        boolean complete = game.phase() == HongKongGame.Phase.MATCH_END;
        var payload = replay.payload(HongKongReplay.class);
        var hands = payload.hands();
        int earlier = game.handNumber() - 1;
        if (hands.size() != earlier + (ended ? 1 : 0))
            throw new IllegalArgumentException("Hong Kong table and replay hand counts disagree");
        var startingPoints = earlier == 0 ? List.of(0, 0, 0, 0) : hands.get(earlier - 1).finalPoints();
        if (!rules.equals(payload.rules()) || replay.complete() != complete
            || (lifecycle == Lifecycle.FINISHED) != complete
            || confirmed != 0 && game.phase() != HongKongGame.Phase.HAND_END
            || !replay.participants().equals(recordedRoster(roster(participants())))
            || !hands.isEmpty() && hands.get(0).manual() != manual
            || !game.save().deal().startingPoints().equals(startingPoints)
            || ended && !hands.get(earlier).equals(game.recordHand()))
            throw new IllegalArgumentException("Hong Kong table and replay histories disagree");
    }

    public record State(int format, TableSession.State room, HongKongRules rules, List<Integer> stock, int confirmed,
                        TimeControl timeControl, List<TimeControl.Clock> clocks, int age, boolean manualTimeout,
                        HongKongGameState game, ReplayMatch replay, List<ReplayMatch> archiveQueue) {
        public static final int FORMAT = 1;

        public State {
            Objects.requireNonNull(room);
            Objects.requireNonNull(rules);
            Objects.requireNonNull(timeControl);
            stock = List.copyOf(stock);
            clocks = List.copyOf(clocks);
            archiveQueue = List.copyOf(archiveQueue);
            boolean active = game != null;
            if (format != FORMAT || room.variant() != HongKongDefinition.HONG_KONG || room.capacity() != 4
                || confirmed < 0 || confirmed >= 15 || age < 0 || age > MAX_AGE || clocks.size() != (active ? 4 : 0)
                || clocks.stream().anyMatch(clock -> clock.active() || clock.moveTicks() < 0 || clock.reserveTicks() < 0
                    || clock.moveTicks() > timeControl.moveSeconds() * 20 || clock.reserveTicks() > timeControl.reserveSeconds() * 20)
                || manualTimeout && !room.manual() || !stock.isEmpty() && !HongKongRules.validStock(stock)
                || (room.lifecycle() == Lifecycle.LOBBY) == active || (replay != null) != active
                || active && (game.manual() != room.manual() || !game.stock().equals(stock) || !game.rules().equals(rules))
                || !active && (age != 0 || confirmed != 0))
                throw new IllegalArgumentException("Invalid Hong Kong table save");
        }
    }

    public record View(UUID tableId, UUID incarnation, long revision, List<TableParticipant> participants,
                       int seated, int confirmed, boolean paused, List<TimeControl.Clock> clocks, int settlementTicks,
                       HongKongView game) {
        public View {
            Objects.requireNonNull(tableId);
            Objects.requireNonNull(incarnation);
            Objects.requireNonNull(game);
            participants = roster(participants);
            clocks = List.copyOf(clocks);
            if (revision < 1 || seated < 0 || seated > 15 || confirmed < 0 || confirmed >= 15
                || confirmed != 0 && game.phase() != HongKongGame.Phase.HAND_END || game.viewerSeat() == -2
                || game.viewerSeat() >= 0 && (seated & 1 << game.viewerSeat()) == 0
                || paused && !game.actions().isEmpty() || clocks.size() != 4 || settlementTicks < 0
                || settlementTicks > SETTLEMENT_TICKS || clocks.stream().anyMatch(clock -> clock.moveTicks() < 0
                    || clock.reserveTicks() < 0 || paused && clock.active()))
                throw new IllegalArgumentException("Invalid Hong Kong table view");
        }

        public boolean canConfirmNextHand() {
            return !paused && game.viewerSeat() >= 0 && game.phase() == HongKongGame.Phase.HAND_END
                && (confirmed & 1 << game.viewerSeat()) == 0;
        }
    }

    private static List<TableParticipant> roster(List<TableParticipant> participants) {
        var copy = List.copyOf(participants);
        var identities = new HashSet<UUID>();
        if (copy.size() != 4 || copy.stream().anyMatch(player -> player.id() == null || player.entityBot()
            || player.externalBotId() != null || player.bot() && player.difficulty() != BotDifficulty.EASY
            || !identities.add(player.id())))
            throw new IllegalArgumentException("A Hong Kong match requires four distinct participants in seat order");
        return copy;
    }

    private static List<ReplayMatch.Participant> recordedRoster(List<TableParticipant> roster) {
        return roster.stream().map(player -> new ReplayMatch.Participant(player.id(), ReplayMatch.recordedName(player.name()), player.bot())).toList();
    }
}
