package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class SichuanSession extends TableSession {
    private static final int SETTLEMENT_TICKS = 200;
    private SichuanRules rules = SichuanPreset.SBR_2025.config();
    private SichuanGame game;
    @Override protected long matchDecision() { return game == null ? decision : game.decision(); }
    private List<Integer> stock = List.of();
    private TimeControl timeControl = TimeControl.DEFAULT;
    private final List<TimeControl.Clock> clocks = new ArrayList<>();
    private int age;
    private int confirmed;
    private ReplayMatch replay;
    private SichuanReplayRecorder recorder;
    private final List<ReplayMatch> archiveQueue = new ArrayList<>();
    private boolean manualTimeout;

    public SichuanSession(UUID tableId, long seed) { this(tableId, seed, SichuanPreset.SBR_2025.config()); }
    public SichuanSession(UUID tableId, long seed, SichuanRules rules) {
        super(tableId, MahjongVariant.SICHUAN, 4, seed);
        this.rules = Objects.requireNonNull(rules);
    }
    public SichuanGame game() { return game; }
    public SichuanRules rules() { return rules; }
    public TimeControl timeControl() { return timeControl; }
    public SichuanRoomSettings roomSettings() { return new SichuanRoomSettings(rules, timeControl, worldPolicy.allowCustomRules()); }
    protected boolean allowsBots() { return worldPolicy.allowBots(); }
    protected void addBotChoices(List<RoomAction> actions, int target, Participant member) {
        if (!member.bot) actions.add(new RoomAction(RoomAction.Type.SET_BOT, List.of(target, 0)));
    }
    protected void setBotChoice(int target, int choice) {
        if (choice != 0) throw new IllegalArgumentException("Unknown Sichuan bot");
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
    protected boolean canReturnToLobby(int seat) { return seat == host(); }
    public boolean equipped() { return Tile.validSichuanSet(stock); }
    public boolean configureEquipment(boolean manual, List<Integer> tiles) {
        Objects.requireNonNull(tiles);
        if (!lobby() || exitVote != null) return false;
        if (!tiles.isEmpty() && !Tile.validSichuanSet(tiles)) throw new IllegalArgumentException("Sichuan requires 108 suited tiles");
        if (this.manual == manual && stock.equals(tiles)) return false;
        if (this.manual != manual) {
            seating = new RoomSeating();
            timeControl = manual ? TimeControl.MANUAL : TimeControl.DEFAULT;
            manualTimeout = false;
        }
        this.manual = manual; stock = List.copyOf(tiles); resetReadiness(); changed(true); return true;
    }
    @Override public boolean manualTimeout() { return manualTimeout; }
    @Override public boolean configureManualTimeout(UUID actor, long expectedDecision, boolean enabled) {
        if (!manual || manualTimeout == enabled || !lobby() || exitVote != null || !isHost(actor) || expectedDecision != decision) return false;
        manualTimeout = enabled; resetReadiness(); changed(true); return true;
    }
    public boolean configureClock(UUID actor, TimeControl control) {
        if (!lobby() || exitVote != null || !isHost(actor)) return false;
        timeControl = Objects.requireNonNull(control); resetReadiness(); changed(true); return true;
    }
    public boolean configureRules(UUID actor, long expectedDecision, SichuanRules rules) {
        if (!lobby() || exitVote != null || !isHost(actor) || expectedDecision != decision || !worldPolicy.allowCustomRules()) return false;
        this.rules = Objects.requireNonNull(rules); resetReadiness(); changed(true); return true;
    }
    protected void startMatch() {
        resetAutomation();
        if (!equipped()) throw new IllegalStateException("Cannot start Sichuan without stock");
        game = new SichuanGame(seed, rules, stock, manual, debug.wallSeed(seed, 0)); lifecycle = Lifecycle.PLAYING;
        if (worldPolicy.replaysEnabled()) {
            long now = System.currentTimeMillis();
            replay = new ReplayMatch(UUID.randomUUID(), tableId, now, now,
                participants().stream().map(player -> new ReplayMatch.Participant(player.id(), player.name(), player.bot())).toList(),
                MahjongVariant.SICHUAN, false, null, null, new SichuanReplay(rules, List.of()), null);
            // An ordinary-table hand is recorded from its finished deal.
            recorder = manual ? null : new SichuanReplayRecorder(game);
        }
        for (int seat = 0; seat < 4; seat++) clocks.add(new TimeControl.Clock(timeControl.moveSeconds() * 20, timeControl.reserveSeconds() * 20, false));
        age = 0; confirmed = 0; renewIncarnation();
    }
    protected void clearMatch() {
        if (replay != null && !replay.complete() && replay.handCount() > 0) archiveQueue.add(replay);
        game = null; replay = null; recorder = null; clocks.clear(); age = 0; confirmed = 0;
        configureWorld(worldPolicy);
    }
    public boolean confirmNextHand(UUID actor, UUID expectedTable, UUID expectedIncarnation, long expectedDecision) {
        if (game == null || paused() || exitVote != null || game.phase() != SichuanGame.Phase.HAND_END) return false;
        int seat = authorize(actor, expectedTable, expectedIncarnation, expectedDecision, game.decision());
        if (seat < 0 || (confirmed & (1 << seat)) != 0) return false;
        confirmed |= 1 << seat;
        if (confirmed == 15) nextHand();
        changed(false); return true;
    }
    private void nextHand() {
        resetAutomation();
        if (!game.nextHand(debug)) throw new IllegalStateException("Sichuan hand cannot advance");
        if (replay != null) recorder = manual ? null : new SichuanReplayRecorder(game);
        age = 0; confirmed = 0;
        for (int seat = 0; seat < 4; seat++) clocks.set(seat,
            new TimeControl.Clock(timeControl.moveSeconds() * 20, timeControl.reserveSeconds() * 20, false));
        changed(false);
    }
    public boolean act(UUID actor, UUID expectedTable, UUID expectedIncarnation, long expectedDecision, int index) {
        if (game == null || paused() || exitVote != null) return false;
        int seat = authorize(actor, expectedTable, expectedIncarnation, expectedDecision, game.decision());
        return seat >= 0 && apply(seat, expectedDecision, index);
    }
    private boolean apply(int seat, long expectedDecision, int index) {
        var options = recorder == null ? null : game.actions(seat);
        var before = recorder == null ? null : game.save();
        if (!game.act(seat, expectedDecision, index)) return false;
        if (recorder != null) {
            recorder.accepted(before, seat, options, index, game);
            if (game.ended()) finishReplay();
        } else if (replay != null && !game.physicalPhase() && !game.ended()) recorder = new SichuanReplayRecorder(game);
        if (game.decision() != expectedDecision) {
            age = 0;
            for (int target = 0; target < 4; target++) clocks.set(target,
                new TimeControl.Clock(timeControl.moveSeconds() * 20, clocks.get(target).reserveTicks(), false));
        }
        if (game.phase() == SichuanGame.Phase.HAND_END && !botOnlyMatch())
            for (int bot = 0; bot < 4; bot++) if (participants[bot].bot) confirmed |= 1 << bot;
        if (game.phase() == SichuanGame.Phase.MATCH_END) lifecycle = Lifecycle.FINISHED;
        changed(false); return true;
    }
    public void tick() {
        if (!tickRoom()) return;
        if (game == null) { tickLobbyBots(); return; }
        if (lifecycle == Lifecycle.FINISHED && !automatedMatchResult()) return;
        age = Math.min(14_400, age + 1);
        if (lifecycle == Lifecycle.FINISHED) { tickFinishedMatch(age, SETTLEMENT_TICKS); return; }
        if (game.phase() == SichuanGame.Phase.HAND_END) {
            if (age >= debug.resultTicks(SETTLEMENT_TICKS)) nextHand();
            else if (age % 10 == 0) changed(false);
            return;
        }
        tickTurns(List.of(0, 1, 2, 3), clocks, () -> age, game::actions, this::clockActive,
            action -> action.type() == SichuanAction.Type.PASS || manual && (game.physicalPhase() || action.type() == SichuanAction.Type.DRAW),
            action -> action.type() == SichuanAction.Type.DISCARD ? action.tiles().get(0) : Tile.ABSENT,
            seat -> game.view(seat).seats().get(seat).drawn(), this::automaticAction,
            seat -> handling(seat) ? 0 : SichuanBot.choose(game.view(seat)), (seat, index) -> apply(seat, game.decision(), index));
    }
    /** Ordinary tables leave dealing and draws to their players. */
    private boolean handling(int seat) {
        var actions = game.actions(seat);
        return manual && (game.physicalPhase() || actions.size() == 1 && actions.get(0).type() == SichuanAction.Type.DRAW);
    }
    private int automaticAction(int seat) {
        var actions = game.actions(seat);
        if (handling(seat)) return age >= AUTO_ACTION_TICKS && (participants[seat].bot
            || participants[seat].presence == PlayerPresence.DISCONNECTED) ? 0 : -1;
        if (actions.size() == 1 && actions.get(0).type() == SichuanAction.Type.DRAW)
            return age >= AUTO_ACTION_TICKS ? 0 : -1;
        if (participants[seat].bot) return -1;
        int automatic = age >= AUTO_ACTION_TICKS ? SichuanAutomation.action(automation.get(seat), game.view(seat)) : -1;
        if (automatic >= 0) return automatic;
        var clock = clocks.get(seat);
        if (clockActive(seat) && clock.moveTicks() + clock.reserveTicks() == 0)
            for (int index = 0; index < actions.size(); index++)
                if (actions.get(index).type() == SichuanAction.Type.VOID_SUIT) return index;
        return -1;
    }
    private boolean clockActive(int seat) {
        var actions = game.actions(seat);
        if (handling(seat)) return manualTimeout && humanClockActive(seat) && participants[seat].presence != PlayerPresence.DISCONNECTED;
        return humanClockActive(seat) && !actions.isEmpty()
            && !(actions.size() == 1 && actions.get(0).type() == SichuanAction.Type.DRAW);
    }
    public View view(UUID recipient) {
        if (game == null) return null;
        boolean blocked = paused() || exitVote != null;
        var visibleClocks = new ArrayList<TimeControl.Clock>();
        for (int seat = 0; seat < 4; seat++) {
            var clock = clocks.get(seat);
            visibleClocks.add(new TimeControl.Clock(clock.moveTicks(), clock.reserveTicks(), !blocked && clockActive(seat)));
        }
        return new View(tableId, incarnation, revision, blocked, visibleClocks, confirmed,
            game.phase() == SichuanGame.Phase.HAND_END ? Math.max(1, debug.resultTicks(SETTLEMENT_TICKS) - age) : 0,
            SichuanView.project(game, viewerSeat(recipient), !blocked));
    }
    private void finishReplay() {
        replay = replay.appendSichuan(recorder.finish(game), game.phase() == SichuanGame.Phase.MATCH_END);
        recorder = null;
        if (replay.complete()) archiveQueue.add(replay);
    }
    public List<ReplayMatch> pendingReplays() { return List.copyOf(archiveQueue); }
    public void acknowledgeReplay(UUID id) { archiveQueue.removeIf(match -> match.id().equals(id)); }
    public State save() {
        return new State(State.FORMAT, saveRoom(), rules, stock, timeControl, clocks, age, confirmed,
            game == null ? null : game.save(), replay, recorder == null ? null : recorder.save(), archiveQueue, manualTimeout);
    }
    public static SichuanSession restore(State state) {
        var session = new SichuanSession(state.room().tableId(), state.room().seed());
        session.restoreRoom(state.room()); session.rules = state.rules(); session.stock = state.stock(); session.timeControl = state.timeControl();
        session.clocks.addAll(state.clocks()); session.age = state.age(); session.confirmed = state.confirmed();
        session.manualTimeout = state.manualTimeout();
        session.game = state.game() == null ? null : SichuanGame.restore(state.game());
        session.replay = state.replay();
        session.recorder = state.recorder() == null ? null : new SichuanReplayRecorder(state.recorder());
        for (var archived : state.archiveQueue()) ReplayCodec.validate(archived);
        session.archiveQueue.addAll(state.archiveQueue());
        if (session.replay != null) {
            for (int index = 0; index < session.replay.handCount(); index++) SichuanReplayPlayback.timeline(session.replay, index);
            if (state.recorder() != null) {
                var reconstructed = SichuanReplayPlayback.reconstruct(state.rules(), state.game().completedHands(), state.recorder()).save();
                var current = state.game();
                var normalized = new SichuanGame.State(reconstructed.format(), reconstructed.rules(), current.nextWallSeed(),
                    reconstructed.handNumber(), reconstructed.completedHands(), reconstructed.phase(), current.revision(), current.decision(),
                    reconstructed.turn(), reconstructed.wall(), reconstructed.players(), reconstructed.focus(), reconstructed.supplier(),
                    reconstructed.pendingKong(), reconstructed.replacementDraw(), reconstructed.afterKong(), reconstructed.kongLedgerStart(),
                    reconstructed.responses(), reconstructed.wins(), reconstructed.ledger(), reconstructed.result(),
                    current.manual(), current.handling());
                if (!current.equals(normalized)) throw new IllegalArgumentException("Sichuan recorder disagrees with saved game");
            }
        }
        return session;
    }
    public record State(int format, TableSession.State room, SichuanRules rules, List<Integer> stock,
                        TimeControl timeControl, List<TimeControl.Clock> clocks, int age, int confirmed, SichuanGame.State game,
                        ReplayMatch replay, SichuanReplayRecorder.State recorder, List<ReplayMatch> archiveQueue, boolean manualTimeout) {
        public static final int FORMAT = 7;
        public State {
            Objects.requireNonNull(room); Objects.requireNonNull(rules); Objects.requireNonNull(timeControl);
            stock = List.copyOf(stock); clocks = List.copyOf(clocks);
            archiveQueue = List.copyOf(archiveQueue);
            if (replay != null && (game == null || replay.variant() != MahjongVariant.SICHUAN || !replay.tableId().equals(room.tableId())
                || !replay.sichuan().rules().equals(rules) || replay.handCount() != game.completedHands().size()
                || replay.complete() != (game.phase() == SichuanGame.Phase.MATCH_END)
                || !replay.participants().equals(room.participants().stream()
                    .map(player -> new ReplayMatch.Participant(player.id(), player.name(), player.bot())).toList()))
                || recorder != null && (replay == null || game == null || game.result() != null || recorder.number() != game.handNumber())
                || replay != null && (game.result() == null && !dealing(game)) != (recorder != null)
                || archiveQueue.stream().map(ReplayMatch::id).distinct().count() != archiveQueue.size()
                || archiveQueue.stream().anyMatch(match -> match.variant() != MahjongVariant.SICHUAN || match.handCount() == 0
                    || !match.tableId().equals(room.tableId()) || replay != null && match.id().equals(replay.id())
                        && (!replay.complete() || !match.equals(replay))))
                throw new IllegalArgumentException("Invalid Sichuan replay state");
            if (replay != null) for (int index = 0; index < replay.handCount(); index++) {
                var hand = replay.sichuan().hands().get(index);
                if (!game.completedHands().get(index).equals(new SichuanGame.Hand(hand.number(), hand.opening().dealer(), hand.result())))
                    throw new IllegalArgumentException("Sichuan replay history disagrees with match");
            }
            if (format != FORMAT || room.variant() != MahjongVariant.SICHUAN || room.capacity() != 4
                || manualTimeout && !room.manual() || game != null && game.manual() != room.manual()
                || !stock.isEmpty() && !Tile.validSichuanSet(stock) || (room.lifecycle() == Lifecycle.LOBBY) != (game == null)
                || game != null && (!Tile.validSichuanSet(stock) || !game.rules().equals(rules)
                    || (room.lifecycle() == Lifecycle.FINISHED) != (game.phase() == SichuanGame.Phase.MATCH_END))
                || clocks.size() != (game == null ? 0 : 4) || age < 0 || age > 14_400 || game == null && age != 0
                || confirmed < 0 || confirmed >= 15 || (game == null || game.phase() != SichuanGame.Phase.HAND_END) && confirmed != 0
                || room.participants().stream().anyMatch(player -> player.entityBot() || player.externalBotId() != null
                    || player.bot() && (player.difficulty() != BotDifficulty.EASY || !player.ready()))
                || game != null && room.participants().stream().anyMatch(player -> player.id() == null)
                || game != null && game.phase() == SichuanGame.Phase.HAND_END && room.hostId() != null
                    && java.util.stream.IntStream.range(0, 4).anyMatch(seat -> room.participants().get(seat).bot()
                        && (confirmed & (1 << seat)) == 0)
                || clocks.stream().anyMatch(clock -> clock.active() || clock.moveTicks() < 0 || clock.moveTicks() > timeControl.moveSeconds() * 20
                    || clock.reserveTicks() < 0 || clock.reserveTicks() > timeControl.reserveSeconds() * 20))
                throw new IllegalArgumentException("Invalid Sichuan session state");
        }
    }
    private static boolean dealing(SichuanGame.State game) {
        return game.phase() == SichuanGame.Phase.SHUFFLE || game.phase() == SichuanGame.Phase.BUILD_WALL || game.phase() == SichuanGame.Phase.DEAL;
    }
    public record View(UUID tableId, UUID incarnation, long revision, boolean paused, List<TimeControl.Clock> clocks,
                       int confirmed, int settlementTicks, SichuanView game) {
        public boolean canConfirmNextHand() {
            return !paused && game.phase() == SichuanGame.Phase.HAND_END && game.viewerSeat() >= 0
                && (confirmed & (1 << game.viewerSeat())) == 0;
        }
        public int confirmedCount() { return Integer.bitCount(confirmed); }
        public View {
            Objects.requireNonNull(tableId); Objects.requireNonNull(incarnation); Objects.requireNonNull(game);
            clocks = List.copyOf(clocks);
            if (revision < 1 || clocks.size() != 4 || paused && (!game.actions().isEmpty() || clocks.stream().anyMatch(TimeControl.Clock::active)))
                throw new IllegalArgumentException("Invalid Sichuan session view");
            if (confirmed < 0 || confirmed >= 15 || settlementTicks < 0 || settlementTicks > SETTLEMENT_TICKS
                || game.phase() != SichuanGame.Phase.HAND_END && (confirmed != 0 || settlementTicks != 0)
                || game.phase() == SichuanGame.Phase.HAND_END && settlementTicks == 0)
                throw new IllegalArgumentException("Invalid Sichuan settlement view");
        }
    }
}
