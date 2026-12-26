package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.UUID;

/** Riichi room configuration, equipment, participants and match lifecycle. */
public final class RiichiSession extends TableSession {
    private RiichiGame game;
    @Override protected long matchDecision() { return decision; }
    RiichiRules rules;
    List<Integer> suppliedTiles;
    TimeControl timeControl = TimeControl.DEFAULT;
    PlayerHandVisibility playerHandVisibility = PlayerHandVisibility.SELF;
    boolean openHands;
    private WashizuSeries washizuSeries;
    private transient List<ExternalBot> externalBots = List.of();
    final List<ReplayMatch> archiveQueue = new ArrayList<>();
    final Map<UUID, Integer> pendingExperience = new java.util.HashMap<>();
    private transient RiichiRig nextRig;

    public RiichiSession(UUID tableId, RiichiPreset preset, long seed) {
        this(tableId, preset.config(), seed);
    }

    public static RiichiRules initialRules() {
        return RiichiPreset.MAHJONG_SOUL_4.config().with(RiichiRuleOption.RED_FIVES, RedFives.NONE.ordinal());
    }

    @Override public boolean permitsDebugPreset(WorldPolicy policy) {
        return policy.forcedPreset() == null || policy.forcedPreset() == rules.preset();
    }

    @Override public boolean queueDebugRig(String scenario) {
        for (var rig : RiichiRig.values()) if (rig.name().equals(scenario)) return queueRig(rig);
        return false;
    }

    @Override public void inheritDebugRig(TableSession previous) {
        if (previous instanceof RiichiSession riichi && riichi.pendingRig() != null) queueRig(riichi.pendingRig());
    }

    public RiichiRig pendingRig() { return nextRig; }

    public boolean queueRig(RiichiRig scenario) {
        if (rules.preset() != RiichiPreset.MAHJONG_SOUL_4) return false;
        nextRig = Objects.requireNonNull(scenario);
        return true;
    }

    void rigWall(Wall wall, int dealer) {
        if (nextRig == null) return;
        if (rules.preset() != RiichiPreset.MAHJONG_SOUL_4) { nextRig = null; return; }
        int target = host() >= 0 ? host() : dealer;
        nextRig.arrange(wall, Math.floorMod(target - dealer, capacity));
        taintDebug();
        nextRig = null;
    }

    public RiichiSession(UUID tableId, RiichiRules rules, long seed) {
        super(tableId, MahjongVariant.RIICHI, rules.players(), seed);
        this.rules = Objects.requireNonNull(rules);
        suppliedTiles = Tile.set(rules.sanma(), rules.redFives());
    }

    public RiichiGame game() { return game; }
    public RiichiRules rules() { return rules; }
    public WashizuSeries washizuSeries() { return washizuSeries; }
    RiichiView.Washizu washizuView() {
        return rules.preset() == RiichiPreset.WASHIZU && washizuSeries != null ? washizuSeries.view() : null;
    }
    void setWashizuSeries(WashizuSeries series) { washizuSeries = series; }
    void clearWashizuCharges() { if (washizuSeries != null) washizuSeries = washizuSeries.clearCharges(); }
    public TimeControl timeControl() { return timeControl; }
    public PlayerHandVisibility playerHandVisibility() { return playerHandVisibility; }
    public boolean openHands() { return openHands; }
    public List<ExternalBot> externalBots() { return externalBots == null ? List.of() : externalBots; }

    public RiichiRoomSettings roomSettings() {
        return new RiichiRoomSettings(rules, timeControl, manualTimeout(), playerHandVisibility, openHands,
            externalBots());
    }

    public RiichiView view(UUID recipient) { return game == null ? null : game.view(recipient); }

    @Override public boolean act(UUID actor, UUID expectedTable, UUID expectedIncarnation, long expectedDecision, int actionIndex) {
        if (game == null || !tableId.equals(expectedTable) || !incarnation.equals(expectedIncarnation)) return false;
        return game.act(actor, expectedDecision, actionIndex);
    }

    @Override public TableSignals signals() {
        RiichiView view = view(null);
        if (view == null) return super.signals();
        int turn = switch (view.phase()) {
            case DRAW, TURN -> view.turn();
            case SHUFFLE, DEAL -> view.handling() != null ? view.turn() : -1;
            case BUILD_WALL -> view.handling() != null
                && view.handling().builtWalls() == (1 << view.rules().players()) - 1 ? view.turn() : -1;
            case REACTION, HAND_END, MATCH_END -> -1;
        };
        int winners = 0;
        for (var win : view.wins()) winners |= 1 << win.seat();
        boolean handEnded = view.phase() == RiichiView.Phase.HAND_END || view.phase() == RiichiView.Phase.MATCH_END;
        return signals(view.dealer(), turn, view.remaining(), winners, handEnded,
            view.seats().stream().map(seat -> (long) seat.points()).toList());
    }

    public RiichiView spectatorView(SpectatorHandVisibility visibility) {
        return game == null ? null : game.spectatorView(visibility);
    }

    public void configureExternalBots(List<ExternalBot> bots) {
        var available = List.copyOf(bots);
        if (available.equals(externalBots())) return;
        externalBots = available;
        if (lobby()) changed(true);
    }

    @Override public boolean allowsCompanionPlayers() { return worldPolicy.allowCompanionPlayers(); }
    @Override protected boolean allowsBots() { return worldPolicy.allowBots(); }

    @Override protected void addBotChoices(List<RoomAction> actions, int target, Participant member) {
        for (var difficulty : BotDifficulty.values())
            if (!member.bot || member.externalBotId != null || difficulty != member.botDifficulty)
                actions.add(new RoomAction(RoomAction.Type.SET_BOT, List.of(target, difficulty.ordinal())));
        if (!manual) for (int bot = 0; bot < externalBots().size(); bot++) {
            var choice = externalBots().get(bot);
            if (choice.supports(rules) && !choice.id().equals(member.externalBotId))
                actions.add(new RoomAction(RoomAction.Type.SET_BOT, List.of(target, BotDifficulty.values().length + bot)));
        }
    }

    @Override protected void setBotChoice(int target, int choice) {
        if (choice < BotDifficulty.values().length) setBot(target, BotDifficulty.values()[choice]);
        else setExternalBot(target, externalBots().get(choice - BotDifficulty.values().length));
    }

    @Override protected boolean canStartMatch() {
        if (!worldPolicy.permitsRules(rules)) return false;
        for (int seat = 0; seat < capacity; seat++) {
            String botId = externalBotId(seat);
            if (botId != null && (manual || externalBots().stream()
                .noneMatch(bot -> bot.id().equals(botId) && bot.supports(rules)))) return false;
        }
        return true;
    }

    @Override public boolean requiresAutomaticTable() { return rules.preset() == RiichiPreset.WASHIZU; }
    @Override public boolean requiresGlassSet() { return rules.preset() == RiichiPreset.WASHIZU; }
    @Override protected boolean fixedSeats() { return rules.preset() == RiichiPreset.WASHIZU; }
    @Override boolean continuingMatch() { return washizuSeries != null; }

    @Override public boolean equipped() {
        return suppliedTiles.size() == (rules.sanma() ? 108 : 136) && rules.allows(RedFives.of(suppliedTiles));
    }

    @Override public List<Integer> requiredTiles() { return Tile.set(rules.sanma(), rules.redFives()); }
    @Override public int diceCount() { return rules.holeWall() ? 0 : super.diceCount(); }
    @Override public int startingPaymentBalance() { return rules.startingPoints(); }
    @Override public boolean requiresPaymentReserve() { return !rules.bankruptcy(); }
    @Override public int paymentBalance(int seat) { return game == null || seat >= capacity ? 0 : game.points(seat); }
    @Override public int paymentDeposits() { return game == null ? 0 : game.riichiSticks(); }

    @Override public boolean configureEquipment(boolean manual, List<Integer> tiles) {
        Objects.requireNonNull(tiles);
        if (!lobby() || exitVote != null) return false;
        if (!tiles.isEmpty() && (!Tile.validSet(tiles) || tiles.size() != (rules.sanma() ? 108 : 136)))
            throw new IllegalArgumentException("Equipment must contain one complete physical tile set");
        if (this.manual == manual && suppliedTiles.equals(tiles)) return true;
        timeControl = changeTableMode(manual, timeControl);
        suppliedTiles = List.copyOf(tiles);
        resetReadiness();
        changed(true);
        return true;
    }

    @Override public boolean configureRules(UUID actor, long expectedDecision, TableRules proposal) {
        return proposal instanceof RiichiRules config && configureRules(actor, expectedDecision, config);
    }

    public boolean configureRules(UUID actor, long expectedDecision, RiichiRules config) {
        if (config == null || !worldPolicy.permitsRules(config) || !lobby() || exitVote != null || !isHost(actor)
            || expectedDecision != decision || rules.equals(config) || config.players() == 3 && participants[3].id != null) return false;
        applyRules(config);
        changed(true);
        return true;
    }

    public boolean configureStockRedFives(RedFives reds) {
        if (!lobby() || exitVote != null || !rules.preset().allows(reds) || rules.redFives() == reds) return false;
        applyRules(rules.with(RiichiRuleOption.RED_FIVES, reds.ordinal()));
        changed(true);
        return true;
    }

    private void applyRules(RiichiRules config) {
        // Washizu mahjong keeps the chosen seats, so a seating begun under the other scheme no longer applies.
        if (rules.players() != config.players()
            || (rules.preset() == RiichiPreset.WASHIZU) != (config.preset() == RiichiPreset.WASHIZU)) seating = new RoomSeating();
        rules = config;
        capacity = config.players();
        washizuSeries = null;
        releaseDisallowedExternalBots();
        resetReadiness();
    }

    private void releaseDisallowedExternalBots() {
        if (rules.allowsExternalBots()) return;
        for (int seat = 0; seat < capacity; seat++) {
            if (externalBotId(seat) == null) continue;
            resetSeating();
            removeMember(seat);
        }
    }

    @Override public void configureWorld(WorldPolicy policy) {
        Objects.requireNonNull(policy);
        WorldPolicy previous = worldPolicy;
        boolean changed = !policy.equals(previous);
        boolean decisionChanged = lobby()
            && (policy.allowBots() != previous.allowBots() || policy.forcedPreset() != previous.forcedPreset());
        super.configureWorld(policy);
        if (!policy.allowExperienceRewards() && !pendingExperience.isEmpty()) {
            pendingExperience.clear();
            changed = true;
        }
        if (lobby()) {
            decisionChanged |= removeDisallowedLobbyBots();
            RiichiRules constrained = rules;
            if (policy.forcedPreset() != null && rules.preset() != policy.forcedPreset()
                && (policy.forcedPreset().players() == rules.players()
                    || java.util.stream.IntStream.range(policy.forcedPreset().players(), rules.players())
                        .allMatch(seat -> participants[seat].id == null)))
                constrained = rules.withPreset(policy.forcedPreset());
            if (!policy.allowCustomRules() && constrained.custom())
                constrained = constrained.withPreset(constrained.preset());
            if (!rules.equals(constrained)) {
                applyRules(constrained);
                changed = true;
                decisionChanged = true;
            }
        }
        if (decisionChanged) changed(true);
        else if (changed) changed(false);
    }

    public boolean configureHandVisibility(UUID actor, long expectedDecision, PlayerHandVisibility visibility) {
        if (visibility == null || visibility == playerHandVisibility || !lobby() || exitVote != null
            || !isHost(actor) || expectedDecision != decision) return false;
        playerHandVisibility = visibility;
        resetReadiness();
        changed(true);
        return true;
    }

    public boolean configureOpenHands(UUID actor, long expectedDecision, boolean enabled) {
        if (openHands == enabled || !lobby() || exitVote != null
            || !isHost(actor) || expectedDecision != decision) return false;
        openHands = enabled;
        resetReadiness();
        changed(true);
        return true;
    }

    public boolean configureClock(UUID actor, TimeControl control) {
        if (!lobby() || exitVote != null || !isHost(actor)) return false;
        timeControl = Objects.requireNonNull(control);
        resetReadiness();
        changed(true);
        return true;
    }

    public List<ReplayMatch> pendingReplays() { return List.copyOf(archiveQueue); }
    public void acknowledgeReplay(UUID id) { archiveQueue.removeIf(match -> match.id().equals(id)); }
    @Override public Map<UUID, Integer> pendingExperience() { return Map.copyOf(pendingExperience); }
    @Override public boolean hasPendingSideEffects() {
        return super.hasPendingSideEffects() || !pendingExperience.isEmpty();
    }
    public void validate() {
        validateRoom();
        if (washizuSeries != null) {
            if (!washizuSeries.matchesRules(rules)) throw new IllegalStateException("Washizu series does not match the rules");
            if (game != null && game.initialDealer != washizuSeries.initialDealer())
                throw new IllegalStateException("Washizu series dealer does not match the active match");
            if (game == null && (washizuSeries.finished() || washizuSeries.hanchan() >= washizuSeries.totalHanchan()
                || !washizuSeries.charges().isEmpty() || !rosterMatchesSeries()))
                throw new IllegalStateException("Invalid Washizu series lobby state");
        }
        if (game != null) game.validate();
    }
    @Override public int takeExperience(UUID player) {
        Integer amount = pendingExperience.remove(player);
        return amount == null ? 0 : worldPolicy.limitExperienceChange(amount);
    }

    boolean hasExternalBot() {
        for (int seat = 0; seat < rules.players(); seat++) if (externalBotId(seat) != null) return true;
        return false;
    }

    public State save() {
        return new State(State.FORMAT, saveRoom(), rules, suppliedTiles, timeControl, manualTimeout(),
            playerHandVisibility, openHands, archiveQueue, pendingExperience,
            game == null ? null : game.save(), washizuSeries);
    }

    public static RiichiSession restore(State state) {
        Objects.requireNonNull(state);
        ReplayCodec.validateHistory(state.room().tableId(), MahjongVariant.RIICHI,
            state.game() == null ? null : state.game().replay(), state.archiveQueue());
        var session = new RiichiSession(state.room().tableId(), state.rules(), state.room().seed());
        session.restoreRoom(state.room());
        session.rules = state.rules();
        session.suppliedTiles = state.suppliedTiles();
        session.timeControl = state.timeControl();
        session.restoreManualTimeout(state.manualTimeout());
        session.playerHandVisibility = state.playerHandVisibility();
        session.openHands = state.openHands();
        session.archiveQueue.addAll(state.archiveQueue());
        session.pendingExperience.putAll(state.pendingExperience());
        session.washizuSeries = state.washizuSeries();
        if (session.lobby()) {
            session.releaseDisallowedExternalBots();
            if (session.washizuSeries != null && !session.rosterMatchesSeries()) session.washizuSeries = null;
        }
        if (state.game() != null) session.game = RiichiGameState.restore(session, state.game());
        return session;
    }

    public record State(int format, TableSession.State room, RiichiRules rules, List<Integer> suppliedTiles,
                        TimeControl timeControl, boolean manualTimeout, PlayerHandVisibility playerHandVisibility,
                        boolean openHands, List<ReplayMatch> archiveQueue,
                        Map<UUID, Integer> pendingExperience, RiichiGameState game, WashizuSeries washizuSeries) {
        public static final int FORMAT = 8;

        public State {
            if (format != FORMAT) throw new IllegalArgumentException("Unsupported Riichi session format");
            Objects.requireNonNull(room);
            Objects.requireNonNull(rules);
            Objects.requireNonNull(timeControl);
            Objects.requireNonNull(playerHandVisibility);
            suppliedTiles = List.copyOf(suppliedTiles);
            archiveQueue = List.copyOf(archiveQueue);
            pendingExperience = Map.copyOf(pendingExperience);
            if (room.variant() != MahjongVariant.RIICHI || room.capacity() != rules.players()
                || manualTimeout && !room.manual()
                || !suppliedTiles.isEmpty() && (!Tile.validSet(suppliedTiles)
                    || suppliedTiles.size() != (rules.sanma() ? 108 : 136))
                || (room.lifecycle() == Lifecycle.LOBBY) != (game == null)
                || game != null && (room.lifecycle() == Lifecycle.FINISHED)
                    != (game.phase() == RiichiGame.Phase.MATCH_END))
                throw new IllegalArgumentException("Invalid Riichi session state");
            if (game != null && rules.preset() == RiichiPreset.WASHIZU && (washizuSeries == null
                || room.participants().stream().anyMatch(member -> member.externalBotId() != null)))
                throw new IllegalArgumentException("Invalid Washizu match setup");
            if (washizuSeries != null) {
                if (!washizuSeries.matchesRules(rules))
                    throw new IllegalArgumentException("Washizu series does not match the rules");
                if (game == null) {
                    if (washizuSeries.finished() || washizuSeries.hanchan() >= washizuSeries.totalHanchan()
                        || !washizuSeries.charges().isEmpty())
                        throw new IllegalArgumentException("Invalid Washizu series lobby state");
                } else {
                    if (game.initialDealer() != washizuSeries.initialDealer()
                        || washizuSeries.finished() != (game.phase() == RiichiGame.Phase.MATCH_END
                            && (washizuSeries.exhausted() || washizuSeries.hanchan() == washizuSeries.totalHanchan()))
                        || game.phase() != RiichiGame.Phase.HAND_END && game.phase() != RiichiGame.Phase.MATCH_END
                            && !washizuSeries.charges().isEmpty())
                        throw new IllegalArgumentException("Invalid Washizu series match state");
                }
            }
        }
    }

    private List<UUID> currentRoster() {
        var ids = new ArrayList<UUID>(rules.players());
        for (int seat = 0; seat < rules.players(); seat++) ids.add(participants[seat].id);
        return List.copyOf(ids);
    }

    private boolean rosterMatchesSeries() {
        if (washizuSeries == null || rules.players() != 4) return false;
        for (int seat = 0; seat < 4; seat++) {
            if (!Objects.equals(participants[seat].id, washizuSeries.roster().get(seat))) return false;
        }
        return true;
    }

    @Override protected void startMatch() {
        lifecycle = Lifecycle.PLAYING;
        renewIncarnation();
        if (rules.preset() == RiichiPreset.WASHIZU) {
            if (washizuSeries != null && !washizuSeries.finished() && washizuSeries.matchesRules(rules)
                && rosterMatchesSeries()) {
                washizuSeries = washizuSeries.nextHanchan();
            } else {
                int firstDealer = new SplittableRandom(debug.wallSeed(seed, 0)).nextInt(rules.players());
                washizuSeries = WashizuSeries.start(rules, firstDealer, currentRoster());
            }
        } else {
            washizuSeries = null;
        }
        game = new RiichiGame(this);
        game.startMatch();
    }

    @Override protected void clearMatch() {
        boolean finishedMatch = game != null && game.phase() == RiichiGame.Phase.MATCH_END;
        game = null;
        if (washizuSeries != null) {
            if (!finishedMatch || washizuSeries.finished() || !washizuSeries.matchesRules(rules) || !rosterMatchesSeries()) {
                washizuSeries = null;
            } else {
                washizuSeries = washizuSeries.clearCharges();
            }
        }
    }

    @Override protected int settlementPresentationTicks() {
        if (game == null || game.phase() != RiichiGame.Phase.HAND_END && game.phase() != RiichiGame.Phase.MATCH_END) return -1;
        if (game.wins.isEmpty()) return game.result.equals("exhaustive") ? SettlementTiming.DRAW_REVEAL_TICKS + 20 : 0;
        return ScoreAnnouncements.maximumTicks(game.wins);
    }

    @Override protected void nextHand() { game.nextHand(); }

    void matchPhaseChanged(RiichiGame.Phase phase) {
        lifecycle = phase == RiichiGame.Phase.MATCH_END ? Lifecycle.FINISHED : Lifecycle.PLAYING;
        changed(true);
    }

    @Override public void tick() {
        if (game != null) { game.tick(); return; }
        if (tickRoom()) tickLobbyBots();
    }

    @Override protected void rosterChanged() {
        // The room roster is authoritative; an active match holds the same participant objects.
        if (game != null) game.rebindPlayers();
        if (lobby() && washizuSeries != null && !rosterMatchesSeries()) washizuSeries = null;
    }
}
