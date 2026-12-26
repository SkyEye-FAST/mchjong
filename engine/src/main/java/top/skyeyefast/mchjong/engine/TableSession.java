package top.skyeyefast.mchjong.engine;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Arrays;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Mutable room lifecycle shared by the built-in rule runtimes; server adapters serialize access.
 * Seats are zero-based room positions, reassigned by the wind lottery before play.
 */
@VariantApi
public abstract class TableSession {
    public enum Lifecycle { LOBBY, PLAYING, FINISHED }
    public static final int AWAY_GRACE_TICKS = 5 * 20;
    public static final int IDLE_MATCH_TICKS = 15 * 60 * 20;
    public static final int DEAL_TICKS = 56;
    public static final int QUICK_DEAL_TICKS = 24;
    private static final SecureRandom RANDOM = new SecureRandom();
    protected static final int AUTO_ACTION_TICKS = 12;

    UUID tableId;
    MahjongVariant variant;
    int capacity;
    UUID hostId;
    Participant[] participants = new Participant[4];
    RoomSeating seating = new RoomSeating();
    protected Lifecycle lifecycle = Lifecycle.LOBBY;
    long revision = 1;
    long decision = 1;
    protected long seed;
    protected boolean manual;
    private boolean manualTimeout;
    boolean convenienceHints;
    List<MatchAutomation> automation = new ArrayList<>(java.util.Collections.nCopies(4, MatchAutomation.DEFAULT));
    protected ExitVote exitVote;
    UUID pendingLeaveDecision;
    long exitVoteSequence;
    int exitCooldown;
    private int idleMatchTicks;
    private int disconnectedHostTicks;
    private int lobbyTicks;
    protected transient TableDebugSettings debug = new TableDebugSettings();
    boolean debugTainted;
    transient AdvancementFacts.Observer advancementObserver;
    final List<AdvancementFacts.Event> pendingAdvancements = new ArrayList<>();
    private long roomTicks;
    private long lastPacedActionTick;
    // Room-local exclusions survive variant changes, but end with the last human or a closed room, not a save.
    private final Set<UUID> removedPlayers = new HashSet<>();
    protected transient WorldPolicy worldPolicy = WorldPolicy.DEFAULT;
    transient UUID incarnation = UUID.randomUUID();
    private transient boolean quickDeal;
    int dealWaitTicks;

    protected TableSession(UUID tableId, MahjongVariant variant, int capacity, long seed) {
        this.tableId = Objects.requireNonNull(tableId);
        Objects.requireNonNull(variant);
        this.variant = variant;
        this.capacity = capacity;
        this.seed = seed;
        for (int seat = 0; seat < 4; seat++) participants[seat] = new Participant();
        validateRoom();
    }

    public UUID tableId() { return tableId; }
    public UUID incarnation() { return incarnation; }
    public MahjongVariant variant() { return variant; }
    public int capacity() { return capacity; }
    public Lifecycle lifecycle() { return lifecycle; }
    public boolean handInPlay() { return lifecycle == Lifecycle.PLAYING && settlementPresentationTicks() < 0; }

    /** Public spectator-visible match state; variants override this to report hand progress. */
    public TableSignals signals() {
        return signals(-1, -1, 0, 0, false, List.of());
    }

    protected final TableSignals signals(int dealer, int turn, int remaining, int winners, boolean handEnded, List<Long> points) {
        Objects.requireNonNull(points);
        if (!points.isEmpty() && points.size() != capacity) {
            throw new IllegalArgumentException("Invalid points size: " + points.size());
        }
        int occupied = 0;
        for (int seat = 0; seat < capacity; seat++) if (occupied(seat)) occupied++;
        return new TableSignals(lifecycle == Lifecycle.PLAYING, lifecycle == Lifecycle.FINISHED,
            occupied, dealer, dealing() ? -1 : turn, remaining, winners, handEnded, points);
    }
    public long revision() { return revision; }
    public long decision() { return decision; }
    public RoomSeating.Stage seatingStage() { return seating.stage; }
    public boolean lobby() { return lifecycle == Lifecycle.LOBBY; }
    public boolean manual() { return manual; }
    /** Configures whether automatic deals use the quick duration; manual handling always uses {@code 0}. */
    public final void configureDeal(boolean quick) { quickDeal = quick; }
    /** Configured deal duration in server ticks, or {@code 0} with manual handling. */
    public final int dealTicks() { return manual ? 0 : quickDeal ? QUICK_DEAL_TICKS : DEAL_TICKS; }
    protected final void beginDeal() { dealWaitTicks = dealTicks(); }
    /** Consumes one tick of the deal wait and returns true while the wait is still running. */
    protected final boolean tickDeal() {
        if (dealWaitTicks <= 0) return false;
        if (--dealWaitTicks == 0) changed(false);
        return true;
    }
    public boolean dealing() { return dealWaitTicks > 0; }
    public final int dealWaitTicks() { return dealWaitTicks; }
    public final void configureDebug(TableDebugSettings settings) {
        debug = Objects.requireNonNull(settings);
        if (lifecycle == Lifecycle.PLAYING || lobby() && seating.stage != RoomSeating.Stage.GATHERING)
            checkDebugTaint();
    }

    private void checkDebugTaint() {
        if (!debugTainted && (debug.autoplay || debug.unattended || debug.seed != null
            || !debug.clock || debug.paceMillis != 0 || debug.resultDelayMillis != 0)) {
            taintDebug();
        }
    }

    void taintDebug() {
        pendingAdvancements.clear();
        if (!debugTainted) {
            debugTainted = true;
            changed(false);
        }
    }
    public boolean permitsDebugPreset(WorldPolicy policy) { return true; }
    public boolean queueDebugRig(String scenario) { return false; }
    public void inheritDebugRig(TableSession previous) {}

    /** Starts a fully equipped empty room using the ordinary wind lottery and start checks. */
    public final boolean startBotMatch() {
        if (!canStartBotMatch()) return false;
        taintDebug();
        for (int seat = 0; seat < capacity; seat++) setBot(seat, BotDifficulty.EASY);
        beginSeating();
        if (seating.stage == RoomSeating.Stage.DRAWING) {
            for (int seat = 0; seat < capacity; seat++) seating.draw(seat, Integer.numberOfTrailingZeros(seating.available));
            assignSeats();
        }
        if (!allReady()) throw new IllegalStateException("Computer players cannot start the prepared room");
        startMatch();
        return true;
    }

    public final boolean canStartBotMatch() {
        return lobby() && hostId == null && capacity == 4 && equipped() && allowsBots() && canStartMatch()
            && Arrays.stream(participants).noneMatch(member -> member.id != null);
    }

    /**
     * Starts a prepared debug room with the previous lobby's physically seated participants in place and its hint
     * setting where the variant and world allow hints.
     */
    public final boolean startSeatedMatch(TableSession previous) {
        if (!previous.lobby() || !lobby() || !tableId.equals(previous.tableId)
            || !equipped() || !canStartMatch()) return false;
        int seated = 0;
        for (int seat = 0; seat < previous.capacity; seat++) {
            var member = previous.participants[seat];
            if (!seatedEntity(member)) continue;
            if (seat >= capacity || member.entityBot && !allowsCompanionPlayers()) return false;
            seated++;
        }
        if (seated < capacity && !allowsBots()) return false;
        followRoom(previous);
        convenienceHints = previous.convenienceHints && allowsConvenienceHints();
        for (int seat = 0; seat < capacity; seat++) {
            var member = previous.participants[seat];
            if (seat < previous.capacity && seatedEntity(member)) {
                participants[seat] = Participant.restore(member.snapshot());
                participants[seat].ready = true;
                participants[seat].presence = PlayerPresence.SEATED;
                participants[seat].presenceKnown = true;
                if (!member.bot && (hostId == null || member.id.equals(previous.hostId))) hostId = member.id;
            } else setBot(seat, BotDifficulty.EASY);
        }
        seating.positioned(capacity);
        rosterChanged();
        if (!allReady()) throw new IllegalStateException("Seated participants cannot start the prepared room");
        taintDebug();
        startMatch();
        return true;
    }

    private static boolean seatedEntity(Participant member) {
        return member.id != null && (!member.bot || member.entityBot) && member.presence == PlayerPresence.SEATED;
    }

    /** Keeps snapshots ordered when a server administrator replaces the room at the same table. */
    public final void followRoom(TableSession previous) {
        if (!lobby() || !tableId.equals(previous.tableId)) throw new IllegalArgumentException("Different table");
        revision = Math.max(revision, previous.revision);
        decision = Math.max(decision, previous.decision);
        changed(true);
    }

    public final boolean botOnlyMatch() {
        if (lobby() || hostId != null || !full()) return false;
        for (int seat = 0; seat < capacity; seat++) {
            Participant member = participants[seat];
            if (!member.bot || member.entityBot) return false;
        }
        return true;
    }

    boolean builtInAction(int seat) {
        var member = participants[seat];
        return member.id != null && (member.bot ? member.externalBotId == null : debug.autoplay);
    }

    boolean pacedActionReady(int age) {
        int delay = debug.actionTicks();
        return age >= delay && roomTicks - lastPacedActionTick >= delay;
    }

    void recordPacedAction() { lastPacedActionTick = roomTicks; }
    public void configureWorld(WorldPolicy policy) {
        worldPolicy = Objects.requireNonNull(policy);
        if (!policy.allowConvenienceHints() && convenienceHints) {
            convenienceHints = false;
            changed(false);
        }
    }
    public boolean convenienceHints() { return convenienceHints; }
    public final boolean configureAutomation(UUID actor, UUID expectedTable, UUID expectedIncarnation,
                                             long expectedDecision, MatchAutomation.Option option, boolean enabled) {
        int seat = authorize(actor, expectedTable, expectedIncarnation, expectedDecision, matchDecision());
        if (seat < 0 || participants[seat].bot || manual || lifecycle != Lifecycle.PLAYING
            || paused() || exitVote != null || automation.get(seat).enabled(option) == enabled) return false;
        automation.set(seat, automation.get(seat).with(option, enabled));
        changed(false);
        return true;
    }
    protected abstract long matchDecision();
    protected final void resetAutomation() {
        java.util.Collections.fill(automation, MatchAutomation.DEFAULT);
    }
    protected boolean allowsConvenienceHints() {
        return VariantDefinitions.get(variant).supportsConvenienceHints() && worldPolicy.allowConvenienceHints();
    }

    public boolean configureConvenienceHints(UUID actor, long expectedDecision, boolean enabled) {
        if (!VariantDefinitions.get(variant).supportsConvenienceHints()
            || convenienceHints == enabled || enabled && !allowsConvenienceHints() || !lobby() || exitVote != null
            || !isHost(actor) || expectedDecision != decision) return false;
        convenienceHints = enabled;
        changed(false);
        return true;
    }
    public int host() { return seatOf(hostId); }
    public boolean isHost(UUID actor) { return actor != null && actor.equals(hostId) && seatOf(actor) >= 0; }

    public int seatOf(UUID id) {
        if (id != null) for (int seat = 0; seat < capacity; seat++)
            if (id.equals(participants[seat].id)) return seat;
        return -1;
    }

    public boolean occupied(int seat) {
        return seat >= 0 && seat < capacity && participants[seat].id != null;
    }

    public boolean full() {
        for (int seat = 0; seat < capacity; seat++) if (!occupied(seat)) return false;
        return true;
    }

    public boolean join(UUID id, String name, int seat) {
        if (id == null || removedPlayer(id) || name == null || ReplayMatch.isBlankName(name) || seat < 0 || seat >= capacity) return false;
        int existing = seatOf(id);
        if (existing >= 0) {
            if (existing != seat) return false;
            if (participants[seat].presence != PlayerPresence.SEATED) {
                participants[seat].presence = PlayerPresence.SEATED;
                participants[seat].awayTicks = 0;
                participants[seat].presenceKnown = true;
                pendingLeaveDecision = null;
                idleMatchTicks = 0;
                changed(lobby());
            }
            return true;
        }
        if (!lobby() || exitVote != null || occupied(seat) || name.chars().anyMatch(Character::isISOControl)) return false;
        Participant participant = participants[seat];
        participant.id = id;
        participant.name = ReplayMatch.boundedName(name, 32);
        participant.presence = PlayerPresence.SEATED;
        participant.presenceKnown = true;
        if (hostId == null) hostId = id;
        rosterChanged();
        changed(true);
        return true;
    }

    /**
     * Updates presence from world-observed mounts and connections without modifying either input.
     * Only a unique mount at the assigned seat grants seated presence; client requests cannot assert it.
     * Returns whether presence changed. Lobby presence changes clear the affected participants' readiness.
     */
    public boolean synchronizeSeats(Map<UUID, Integer> mounted, Set<UUID> connected) {
        Objects.requireNonNull(mounted);
        int seenSeats = 0;
        int duplicateSeats = 0;
        for (var entry : mounted.entrySet()) {
            Objects.requireNonNull(entry.getKey());
            int seat = Objects.requireNonNull(entry.getValue());
            if (seat >= 0 && seat < capacity) {
                int bit = 1 << seat;
                duplicateSeats |= seenSeats & bit;
                seenSeats |= bit;
            }
        }
        int uniqueSeats = seenSeats & ~duplicateSeats;
        boolean changed = false;
        for (int seat = 0; seat < capacity; seat++) {
            Participant participant = participants[seat];
            if (participant.id == null || participant.bot && !participant.entityBot) continue;
            boolean unique = (uniqueSeats & (1 << seat)) != 0;
            PlayerPresence previous = participant.presence;
            Integer assigned = unique ? mounted.get(participant.id) : null;
            if (assigned != null && assigned == seat) {
                participant.presence = PlayerPresence.SEATED;
                participant.awayTicks = 0;
            } else if (!participant.entityBot && !connected.contains(participant.id)) {
                participant.presence = PlayerPresence.DISCONNECTED;
                participant.awayTicks = 0;
            } else if (previous == PlayerPresence.SEATED || !participant.presenceKnown) {
                participant.presence = PlayerPresence.AWAY;
                participant.awayTicks = AWAY_GRACE_TICKS;
            }
            participant.presenceKnown = true;
            if (participant.presence == PlayerPresence.DISCONNECTED && participant.id.equals(pendingLeaveDecision))
                pendingLeaveDecision = null;
            if (previous != participant.presence) {
                if (lobby()) participant.ready = false;
                changed = true;
            }
        }
        if (changed) changed(lobby());
        if (hasSeatedHuman()) pendingLeaveDecision = null;
        if (hasSeatedHuman()) idleMatchTicks = 0;
        return changed;
    }

    public int seated() {
        int mask = 0;
        for (int seat = 0; seat < capacity; seat++)
            if (occupied(seat) && participants[seat].presence == PlayerPresence.SEATED) mask |= 1 << seat;
        return mask;
    }

    public boolean hasSeatedHuman() { return seatedHumanMask() != 0; }

    public boolean paused() {
        return lifecycle != Lifecycle.FINISHED && waitingForHuman() && settlementView() == null;
    }

    /** A started match without a seated human that debug settings do not keep running. */
    private boolean waitingForHuman() {
        return !lobby() && !debug.unattended && !botOnlyMatch() && !hasSeatedHuman();
    }

    public abstract TimeControl timeControl();
    public abstract boolean configureClock(UUID actor, TimeControl control);
    public boolean configureRules(UUID actor, long expectedDecision, TableRules rules) { return false; }
    public boolean manualTimeout() { return manualTimeout; }
    public boolean configureManualTimeout(UUID actor, long expectedDecision, boolean enabled) {
        if (!manual || manualTimeout == enabled || !lobby() || exitVote != null
            || !isHost(actor) || expectedDecision != decision) return false;
        manualTimeout = enabled;
        resetReadiness();
        changed(true);
        return true;
    }

    /** Restores the variant codec's manual timeout setting after the room mode has been restored. */
    protected final void restoreManualTimeout(boolean enabled) {
        if (enabled && !manual) throw new IllegalArgumentException("Manual timeout requires a manual table");
        manualTimeout = enabled;
    }

    /** Updates the room mode and resets seating, manual timeout and the clock preset if the mode changes. */
    protected final TimeControl changeTableMode(boolean manual, TimeControl clock) {
        if (this.manual == manual) return clock;
        this.manual = manual;
        manualTimeout = false;
        resetSeating();
        return manual ? TimeControl.MANUAL : TimeControl.DEFAULT;
    }

    public int viewerSeat(UUID recipient) {
        int seat = seatOf(recipient);
        return seat >= 0 && participants[seat].presence == PlayerPresence.SEATED ? seat : -1;
    }

    /** Returns the actor's seated position, or -1 for mismatched request authority or an unseated actor. */
    public int authorize(UUID actor, UUID expectedTable, UUID expectedIncarnation, long expectedDecision,
                         long currentDecision) {
        if (!tableId.equals(expectedTable) || !incarnation.equals(expectedIncarnation)
            || expectedDecision != currentDecision) return -1;
        return viewerSeat(actor);
    }

    protected void changed(boolean invalidateDecision) {
        revision = Math.addExact(revision, 1);
        if (invalidateDecision) decision = Math.addExact(decision, 1);
    }

    protected void resetReadiness() {
        for (Participant participant : participants) participant.ready = participant.bot;
    }

    protected void renewIncarnation() {
        incarnation = UUID.randomUUID();
        changed(true);
    }

    /** Reload never restores a mount or a reusable request token. */
    void restored() {
        validateRoom();
        // Older saves could let a companion take the last seat even with no host.
        if (lobby() && hostId == null && full()
            && Arrays.stream(participants, 0, capacity).allMatch(member -> member.bot)) {
            for (int seat = capacity - 1; seat >= 0; seat--) {
                if (!participants[seat].entityBot) continue;
                participants[seat] = new Participant();
                break;
            }
        }
        renewIncarnation();
        for (Participant participant : participants) {
            participant.presence = participant.bot && !participant.entityBot
                ? PlayerPresence.SEATED : PlayerPresence.DISCONNECTED;
            participant.awayTicks = 0;
            participant.presenceKnown = false;
        }
    }

    /**
     * Creates a lobby session for another variant without changing this session; the caller installs it.
     * Retains human identities at seats within the new capacity, the host, seed, world policy and hint setting.
     * Built-in and external computer players become the new variant's default built-in computer player when the
     * world allows them. Companions leave; their entities rejoin by themselves where the new variant accepts them.
     * Presence is not copied; rules, equipment and seating preparation start fresh with a new incarnation.
     * Returns null for an unchanged variant or a rejected request. Only the current host may switch a
     * lobby in the gathering stage, using its current incarnation and room decision.
     */
    public TableSession selectVariant(UUID actor, UUID incarnation, long expectedDecision, MahjongVariant selected) {
        if (!this.incarnation.equals(incarnation) || selected == null || selected == variant || !lobby() || !isHost(actor)
            || expectedDecision != decision || exitVote != null
            || seating.stage != RoomSeating.Stage.GATHERING) return null;
        TableSession replacement = VariantDefinitions.get(selected).createSession(tableId, seed);
        replacement.worldPolicy = worldPolicy;
        if (VariantDefinitions.get(selected).supportsConvenienceHints() && worldPolicy.allowConvenienceHints())
            replacement.convenienceHints = convenienceHints;
        for (int seat = 0; seat < Math.min(capacity, replacement.capacity); seat++) {
            var member = participants[seat];
            if (member.id == null || member.entityBot) continue;
            if (!member.bot) replacement.participants[seat] = Participant.restore(member.snapshot());
            else if (replacement.allowsBots()) replacement.setBot(seat, BotDifficulty.EASY);
        }
        replacement.hostId = hostId;
        replacement.removedPlayers.addAll(removedPlayers);
        replacement.debug = debug;
        replacement.configureEquipment(manual, List.of());
        replacement.revision = revision;
        replacement.decision = decision;
        replacement.renewIncarnation();
        replacement.rosterChanged();
        return replacement;
    }

    public abstract boolean equipped();
    public abstract boolean configureEquipment(boolean manual, List<Integer> tiles);
    /** Physical tile identities needed from one uniform case, in the variant's stock order. */
    public List<Integer> requiredTiles() { return Tile.set(false, RedFives.NONE); }
    public PaymentMedium paymentMedium() { return VariantDefinitions.get(variant).paymentMedium(); }
    public int diceCount() { return VariantDefinitions.get(variant).diceCount(); }
    public int startingPaymentBalance() { return 500; }
    public boolean requiresPaymentReserve() { return true; }
    /** Whether this session cannot be played on a manual table. */
    public boolean requiresAutomaticTable() { return false; }
    /** Whether this session pairs a glass set with an opaque set. */
    public boolean requiresGlassSet() { return false; }
    /** Returns the seat's current payment balance, saturated at the {@code int} bounds. */
    public abstract int paymentBalance(int seat);
    public int paymentDeposits() { return 0; }
    public Map<UUID, Integer> pendingExperience() { return Map.of(); }
    public int takeExperience(UUID player) { return 0; }
    public boolean act(UUID actor, UUID table, UUID incarnation, long decision, int actionIndex) { return false; }
    private final SettlementTiming settlement = new SettlementTiming();

    /** Returns the presentation allowance for the current result, or -1 during play. */
    protected int settlementPresentationTicks() { return -1; }
    protected void nextHand() { throw new IllegalStateException("No settled hand to advance"); }

    final SettlementTiming.View settlementView() {
        if (settlement.save() == null) {
            int presentation = settlementPresentationTicks();
            if (presentation < 0) return null;
            settlement.begin(presentation, pointsTicks());
            releasePendingAdvancements();
        }
        return settlement.view();
    }

    final void queueAdvancements(List<AdvancementFacts.Event> events) {
        pendingAdvancements.addAll(events);
        if (settlement.save() != null) releasePendingAdvancements();
    }

    void releasePendingAdvancements() {
        if (pendingAdvancements.isEmpty()) return;
        if (!AdvancementFacts.eligible(this)) {
            if (debugTainted) pendingAdvancements.clear();
            return;
        }
        var current = settlement.save();
        if (current != null && current.stage() == SettlementTiming.Stage.PRESENTATION) return;
        boolean releaseMatch = current == null || current.stage() == SettlementTiming.Stage.STANDINGS;
        var released = new ArrayList<AdvancementFacts.Event>();
        var iterator = pendingAdvancements.iterator();
        while (iterator.hasNext()) {
            var event = iterator.next();
            if (releaseMatch || event.stage() == AdvancementFacts.Stage.HAND) {
                released.add(event);
                iterator.remove();
            }
        }
        AdvancementFacts.deliver(this, released);
    }

    private int pointsTicks() { return debug.resultTicks(SettlementTiming.POINTS_TICKS); }

    private int seatedHumanMask() {
        int humans = 0;
        for (int seat = 0; seat < capacity; seat++)
            if (occupied(seat) && !participants[seat].bot && participants[seat].presence == PlayerPresence.SEATED)
                humans |= 1 << seat;
        return humans;
    }

    public final boolean acknowledgeSettlement(UUID actor, UUID table, UUID incarnation, long decision) {
        return settle(authorize(actor, table, incarnation, decision, matchDecision()), true);
    }

    public final boolean confirmNextHand(UUID actor, UUID table, UUID incarnation, long decision) {
        return settle(authorize(actor, table, incarnation, decision, matchDecision()), false);
    }

    final boolean settle(int seat, boolean presented) {
        if (seat < 0 || (seatedHumanMask() & (1 << seat)) == 0 || exitVote != null) return false;
        var view = settlementView();
        if (view == null || view.standings() && !returnAfterStandings()) return false;
        if (!(presented ? settlement.acknowledge(seat) : settlement.vote(seat))) return false;
        if (!presented && settlement.voted(seatedHumanMask())) advanceSettlement();
        else changed(false);
        return true;
    }

    private boolean returnAfterStandings() {
        return variant == MahjongVariant.RIICHI || debug.autoplay || debug.resultDelayMillis > 0 || botOnlyMatch();
    }

    private void advanceSettlement() {
        if (lifecycle != Lifecycle.FINISHED) {
            settlement.clear();
            releasePendingAdvancements();
            nextHand();
        } else if (settlement.view().standings()) {
            returnToLobby(!botOnlyMatch());
        } else {
            settlement.standings(pointsTicks());
            releasePendingAdvancements();
            changed(true);
        }
    }

    /** Returns true while this tick belongs to a hand result or the final standings. */
    protected final boolean tickSettlement() {
        var before = settlementView();
        if (before == null) return false;
        if (before.standings() && !returnAfterStandings()) {
            // A host-controlled standings page has no countdown to release the table.
            int seated = seatedHumanMask();
            int host = host();
            if (seated == 0) {
                if (waitingForHuman()) tickIdleMatch();
            } else if (host >= 0 && presence(host) == PlayerPresence.DISCONNECTED) {
                transferHost(hostId, participants[Integer.numberOfTrailingZeros(seated)].id);
            }
            return true;
        }
        if (settlement.tick(seatedHumanMask(), pointsTicks())) advanceSettlement();
        else {
            var after = settlement.view();
            if (before.stage() != after.stage()) releasePendingAdvancements();
            if (before.stage() != after.stage() || after.ticks() > 0 && after.ticks() % 20 == 0) changed(false);
        }
        return true;
    }
    public abstract void tick();
    public abstract List<ReplayMatch> pendingReplays();
    public abstract void acknowledgeReplay(UUID id);
    public boolean hasPendingSideEffects() { return !pendingReplays().isEmpty(); }
    protected abstract void startMatch();
    protected abstract void clearMatch();

    /** Rebind rule-only seat state after a roster replacement or permutation. */
    protected void rosterChanged() {}
    protected boolean canStartMatch() { return true; }
    /** Whether seat assignment keeps every participant on their current stool instead of shuffling winds. */
    protected boolean fixedSeats() { return false; }
    /** A match continuing across a lobby keeps its roster through short disconnects and world reloads. */
    boolean continuingMatch() { return false; }
    public boolean allowsCompanionPlayers() { return false; }

    boolean removeDisallowedLobbyBots() {
        if (!lobby()) return false;
        boolean removed = false;
        for (int seat = 0; seat < capacity; seat++) {
            var member = participants[seat];
            if (member.bot && !(member.entityBot ? allowsCompanionPlayers() : allowsBots())) {
                participants[seat] = new Participant();
                removed = true;
            }
        }
        if (removed) {
            resetSeating();
            resetReadiness();
            rosterChanged();
        }
        return removed;
    }
    protected final boolean isBot(int seat) { return participants[seat].bot; }
    protected final PlayerPresence presence(int seat) { return participants[seat].presence; }
    protected final MatchAutomation automation(int seat) { return automation.get(seat); }
    protected final void resetSeating() {
        seating = new RoomSeating();
        if (lobby()) debugTainted = false;
    }
    protected boolean allowsBots() { return false; }
    protected void addBotChoices(List<RoomAction> actions, int target, Participant member) {}
    protected boolean canReturnToLobby(int seat) { return false; }
    protected void setBotChoice(int target, int choice) { throw new IllegalStateException("Bots are unavailable"); }

    public boolean trainingSeat(int seat) { return occupied(seat) && participants[seat].bot; }
    public boolean entityBot(UUID id) { int seat = seatOf(id); return seat >= 0 && participants[seat].entityBot; }
    public String externalBotId(int seat) { return trainingSeat(seat) ? participants[seat].externalBotId : null; }

    public boolean joinEntityBot(UUID owner, UUID id, String name, int seat) {
        if (!canAddCompanion(owner, id) || name == null || ReplayMatch.isBlankName(name)
            || name.chars().anyMatch(Character::isISOControl) || seat < 0 || seat >= capacity
            || occupied(seat)) return false;
        setBot(seat, BotDifficulty.EASY);
        var bot = participants[seat];
        bot.id = id;
        String displayName = name.length() > 256 ? name.stripLeading() : name;
        bot.name = ReplayMatch.boundedName(displayName, 256);
        bot.entityBot = true;
        bot.presence = PlayerPresence.SEATED;
        bot.presenceKnown = true;
        resetReadiness();
        changed(true);
        return true;
    }

    /** Checks room and owner eligibility before the host looks for an empty physical seat. */
    public boolean canAddCompanion(UUID owner) {
        int seat = seatOf(owner);
        return owner != null && lobby() && exitVote == null && allowsCompanionPlayers()
            && (seat < 0 ? hostId == null && Arrays.stream(participants, 0, capacity)
                .filter(member -> member.id == null).limit(2).count() == 2 : !participants[seat].bot);
    }

    /** Adds the companion identity checks used for prospective seats and the eventual join. */
    public boolean canAddCompanion(UUID owner, UUID companion) {
        return companion != null && !companion.equals(owner) && seatOf(companion) < 0 && !removedPlayer(companion)
            && canAddCompanion(owner);
    }

    static boolean matchesReplayRoster(ReplayMatch replay, List<TableParticipant> roster) {
        var recorded = replay.participants();
        if (recorded.size() != roster.size()) return false;
        for (int seat = 0; seat < roster.size(); seat++) {
            var player = roster.get(seat);
            var original = recorded.get(seat);
            if (player.bot() != original.bot()) return false;
            // A departing companion leaves a built-in bot in the same seat.
            if ((!player.bot() || player.entityBot())
                && (!original.id().equals(player.id()) || !original.name().equals(ReplayMatch.recordedName(player.name())))) return false;
        }
        return true;
    }

    public void leaveEntityBot(UUID id) {
        int seat = seatOf(id);
        if (seat < 0 || !participants[seat].entityBot) return;
        if (lobby()) removeMember(seat);
        else {
            var bot = participants[seat];
            bot.entityBot = false;
            bot.id = UUID.randomUUID();
            bot.name = "Bot " + (seat + 1);
            bot.presence = PlayerPresence.SEATED;
            bot.awayTicks = 0;
            changed(false);
        }
    }

    public void unseat(UUID actor) { unseat(actor, true); }

    public void unseat(UUID actor, boolean voluntary) {
        int seat = seatOf(actor);
        if (seat < 0 || participants[seat].bot) return;
        if (lobby()) {
            if (exitVote != null) cancelExit();
            if (!voluntary && continuingMatch()) {
                participants[seat].presence = PlayerPresence.DISCONNECTED;
                participants[seat].ready = false;
                changed(true);
            } else removeMember(seat);
            return;
        }
        if (participants[seat].presence == PlayerPresence.DISCONNECTED) return;
        if (participants[seat].presence == PlayerPresence.SEATED) {
            participants[seat].presence = PlayerPresence.AWAY;
            participants[seat].awayTicks = AWAY_GRACE_TICKS;
        }
        pendingLeaveDecision = voluntary && waitingForHuman() ? actor : null;
        changed(false);
    }

    protected final void removeMember(int seat) {
        UUID former = participants[seat].id;
        participants[seat] = new Participant();
        if (Objects.equals(former, hostId)) {
            hostId = null;
            for (Participant remaining : participants) if (remaining.id != null && !remaining.bot) {
                hostId = remaining.id;
                break;
            }
        }
        resetReadiness();
        rosterChanged();
        if (hostId == null) removedPlayers.clear();
        if (hostId == null && Arrays.stream(participants).noneMatch(member -> member.entityBot)) closeMatch();
        changed(true);
    }

    protected final void setBot(int seat, BotDifficulty difficulty) {
        var bot = participants[seat];
        if (!bot.bot) {
            bot = participants[seat] = new Participant();
            bot.id = UUID.randomUUID();
        }
        if (!bot.entityBot) bot.name = "Bot " + (seat + 1);
        bot.bot = bot.ready = true;
        bot.botDifficulty = difficulty;
        bot.externalBotId = null;
        bot.presence = PlayerPresence.SEATED;
        bot.presenceKnown = true;
        rosterChanged();
    }

    protected final void setExternalBot(int seat, ExternalBot external) {
        setBot(seat, BotDifficulty.EASY);
        participants[seat].externalBotId = external.id();
    }

    protected final void assignSeats() {
        Participant[] assigned = participants.clone();
        for (int seat = 0; seat < capacity; seat++) {
            var participant = participants[seat];
            int destination = seating.winds[seat];
            if ((!participant.bot || participant.entityBot) && destination != seat) {
                participant.presence = PlayerPresence.AWAY;
                participant.awayTicks = AWAY_GRACE_TICKS;
            }
            participant.ready = participant.bot;
            if (participant.bot && !participant.entityBot) participant.name = "Bot " + (destination + 1);
            assigned[destination] = participant;
        }
        participants = assigned;
        seating.positioned(capacity);
        rosterChanged();
    }

    public boolean transferHost(UUID actor, UUID successor) {
        int seat = seatOf(successor);
        if (!isHost(actor) || actor.equals(successor) || seat < 0 || participants[seat].bot || exitVote != null) return false;
        hostId = successor;
        changed(true);
        return true;
    }

    public boolean leaveDecision(UUID actor) {
        return actor != null && actor.equals(pendingLeaveDecision) && waitingForHuman();
    }

    public boolean resolveLeave(UUID actor, boolean retain) {
        if (!leaveDecision(actor)) return false;
        pendingLeaveDecision = null;
        if (retain) changed(false);
        else closeMatch();
        return true;
    }

    public boolean requestExit(UUID actor) {
        int seat = seatOf(actor);
        if (seat < 0 || participants[seat].bot || exitVote != null || lifecycle == Lifecycle.FINISHED) return false;
        if (lobby()) {
            if (!isHost(actor)) return false;
            closeMatch();
            return true;
        }
        int humans = (int) Arrays.stream(participants).filter(member -> member.id != null && !member.bot).count();
        if (humans == 1) { closeMatch(); return true; }
        if (exitCooldown > 0) return false;
        exitVote = new ExitVote(++exitVoteSequence, seat, ExitVote.DURATION_TICKS, humans, List.of(seat));
        changed(true);
        return true;
    }

    public boolean answerExit(UUID actor, long voteId, boolean agree) {
        int seat = seatOf(actor);
        if (seat < 0 || participants[seat].bot || exitVote == null || exitVote.id() != voteId) return false;
        if (!agree) { cancelExit(); return true; }
        if (exitVote.agreed().contains(seat)) return false;
        var agreed = new ArrayList<>(exitVote.agreed());
        agreed.add(seat);
        if (agreed.size() == exitVote.required()) closeMatch();
        else {
            exitVote = new ExitVote(voteId, exitVote.requester(), exitVote.ticksLeft(), exitVote.required(), agreed);
            changed(false);
        }
        return true;
    }

    private void cancelExit() {
        exitVote = null;
        exitCooldown = ExitVote.DURATION_TICKS;
        changed(true);
    }

    public final void closeMatch() { returnToLobby(false); }

    public final boolean removedPlayer(UUID id) { return removedPlayers.contains(id); }

    /** Server administrator override; active matches retain their human roster until the match ends. */
    public final boolean removeLobbyPlayer(UUID id) {
        int seat = seatOf(id);
        if (!lobby() || seat < 0 || participants[seat].bot) return false;
        if (exitVote != null) cancelExit();
        removedPlayers.add(id);
        removeMember(seat);
        return true;
    }

    static long randomSeed() { return RANDOM.nextLong(); }

    protected final void returnToLobby(boolean retainParticipants) {
        exitVote = null;
        pendingLeaveDecision = null;
        exitCooldown = 0;
        idleMatchTicks = 0;
        if (!retainParticipants) {
            removedPlayers.clear();
            hostId = null;
            for (int seat = 0; seat < 4; seat++) participants[seat] = new Participant();
        }
        resetReadiness();
        seating = new RoomSeating();
        lifecycle = Lifecycle.LOBBY;
        seed = randomSeed();
        dealWaitTicks = 0;
        settlement.clear();
        releasePendingAdvancements();
        pendingAdvancements.clear();
        debugTainted = false;
        clearMatch();
        rosterChanged();
        renewIncarnation();
    }

    /**
     * Advances wind drawing and readiness for automated seats while the room is open.
     */
    protected final void tickLobbyBots() {
        if (++lobbyTicks < debug.actionTicks()) return;
        lobbyTicks = 0;
        if (seating.stage == RoomSeating.Stage.DRAWING && !debug.autoplay)
            for (int seat = 0; seat < capacity; seat++)
                if (participants[seat].id != null && !participants[seat].bot && seating.winds[seat] < 0) return;
        for (int seat = 0; seat < capacity; seat++) if (builtInAction(seat)) {
            if (!participants[seat].bot && (participants[seat].ready
                || participants[seat].presence != PlayerPresence.SEATED)) continue;
            var actions = roomActions(seat);
            int ready = actions.indexOf(new RoomAction(RoomAction.Type.READY));
            if (ready >= 0) { actRoom(participants[seat].id, decision, actions.get(ready)); return; }
            for (RoomAction action : actions) if (action.type() == RoomAction.Type.DRAW_WIND) {
                actRoom(participants[seat].id, decision, action);
                return;
            }
        }
    }

    /** Advances presence and exit timers and checks whether the rule tick can run. */
    protected final boolean tickRoom() {
        if (lifecycle == Lifecycle.PLAYING || lobby() && seating.stage != RoomSeating.Stage.GATHERING)
            checkDebugTaint();
        for (int seat = 0; seat < capacity; seat++) {
            var participant = participants[seat];
            if (participant.id == null || participant.bot && !participant.entityBot) continue;
            if (participant.presence == PlayerPresence.AWAY && participant.awayTicks > 0) {
                participant.awayTicks--;
            }
            if (participant.presence == PlayerPresence.AWAY && participant.awayTicks == 0) {
                participant.presence = PlayerPresence.DISCONNECTED;
                if (participant.entityBot) { leaveEntityBot(participant.id); continue; }
                changed(lobby());
            }
        }
        int seated = seatedHumanMask();
        if (lobby() && hostId != null && allHumansDisconnected()) {
            if (continuingMatch()) tickIdleMatch();
            else closeMatch();
        }
        if (lobby() && continuingMatch() && seated != 0 && host() >= 0 && presence(host()) == PlayerPresence.DISCONNECTED) {
            if (++disconnectedHostTicks >= AWAY_GRACE_TICKS)
                transferHost(hostId, participants[Integer.numberOfTrailingZeros(seated)].id);
        } else disconnectedHostTicks = 0;
        if (seated != 0) idleMatchTicks = 0;
        if (exitVote != null) {
            if (exitVote.ticksLeft() <= 1) cancelExit();
            else {
                exitVote = new ExitVote(exitVote.id(), exitVote.requester(), exitVote.ticksLeft() - 1,
                    exitVote.required(), exitVote.agreed());
                changed(false);
            }
            return false;
        }
        if (paused()) {
            tickIdleMatch();
            return false;
        }
        if (exitCooldown > 0) exitCooldown--;
        roomTicks++;
        return true;
    }

    private void tickIdleMatch() {
        if (++idleMatchTicks >= IDLE_MATCH_TICKS) closeMatch();
    }

    private boolean allHumansDisconnected() {
        for (Participant member : participants) {
            if (member.id != null && !member.bot && member.presence != PlayerPresence.DISCONNECTED) return false;
        }
        return true;
    }

    protected final boolean humanClockActive(int seat) {
        // Away and disconnected humans keep their clocks, so their turns still time out while someone is seated.
        return debug.clock && !paused() && exitVote == null && !dealing() && occupied(seat)
            && !participants[seat].bot && !debug.autoplay;
    }

    List<TimeControl.Clock> visibleClocks(List<TimeControl.Clock> clocks, IntPredicate active) {
        var visible = new ArrayList<TimeControl.Clock>(capacity);
        for (int seat = 0; seat < capacity; seat++) {
            var clock = clocks.get(seat);
            visible.add(new TimeControl.Clock(clock.moveTicks(), clock.reserveTicks(), active.test(seat)));
        }
        return visible;
    }

    /** Charges all responders before any action can close their shared decision window. */
    protected final <A> void tickTurns(List<Integer> seats, List<TimeControl.Clock> clocks, IntSupplier age,
                                      IntFunction<List<A>> legalActions, IntPredicate clockActive,
                                      Predicate<A> pass, ToIntFunction<A> discardTile, IntUnaryOperator drawn,
                                      IntUnaryOperator automaticAction, IntUnaryOperator botAction,
                                      BiConsumer<Integer, Integer> apply) {
        long token = matchDecision();
        for (int seat = 0; seat < capacity; seat++) if (clockActive.test(seat)) {
            var clock = clocks.get(seat);
            var remaining = new TimeControl.Clock(clock.moveTicks(), clock.reserveTicks(), true).after(50);
            clocks.set(seat, new TimeControl.Clock(remaining.moveTicks(), remaining.reserveTicks(), false));
        }
        for (int seat : seats) {
            if (matchDecision() != token) break;
            var actions = legalActions.apply(seat);
            if (actions.isEmpty()) continue;
            if ((debug.paceMillis > 0 || debug.autoplay) && builtInAction(seat)) {
                int elapsed = age.getAsInt();
                if (pacedActionReady(elapsed)) {
                    int choice = botAction.applyAsInt(seat);
                    if (choice >= 0) {
                        recordPacedAction();
                        apply.accept(seat, choice);
                    }
                }
                continue;
            }
            int choice = debug.paceMillis == 0 || pacedActionReady(age.getAsInt())
                ? automaticAction.applyAsInt(seat) : -1;
            if (choice >= 0) {
                if (debug.paceMillis > 0) recordPacedAction();
                apply.accept(seat, choice);
                continue;
            }
            if (participants[seat].bot) {
                if (age.getAsInt() >= AUTO_ACTION_TICKS) {
                    choice = botAction.applyAsInt(seat);
                    if (choice >= 0) apply.accept(seat, choice);
                }
                continue;
            }
            var clock = clocks.get(seat);
            if (!clockActive.test(seat) || clock.moveTicks() + clock.reserveTicks() != 0) continue;
            int discard = -1;
            int passing = -1;
            for (int index = 0; index < actions.size(); index++) {
                var action = actions.get(index);
                int tile = discardTile.applyAsInt(action);
                if (tile >= 0) {
                    if (discard < 0) discard = index;
                    if (tile == drawn.applyAsInt(seat)) { discard = index; break; }
                } else if (passing < 0 && pass.test(action)) passing = index;
            }
            choice = discard >= 0 ? discard : passing;
            if (choice >= 0) apply.accept(seat, choice);
        }
        if (age.getAsInt() == 1 || age.getAsInt() % 10 == 0) changed(false);
    }

    public List<RoomAction> roomActions(UUID actor) { return roomActions(seatOf(actor)); }

    public final TableRoomView roomView(UUID recipient) {
        int viewer = lobby() ? seatOf(recipient) : viewerSeat(recipient);
        var seats = new ArrayList<TableRoomView.Seat>();
        var available = new ArrayList<Integer>();
        for (int seat = 0; seat < capacity; seat++) {
            var participant = participants[seat];
            seats.add(new TableRoomView.Seat(participant.snapshot(), participant.id == null ? null : participant.presence,
                seating.winds[seat]));
            if ((seating.available & 1 << seat) != 0) available.add(seat);
        }
        return new TableRoomView(tableId, incarnation, revision, decision, variant, lifecycle,
            host(), viewer, manual, equipped(), paused(), seating.stage, available, seats,
            viewer < 0 ? List.of() : roomActions(viewer), exitVote, leaveDecision(recipient),
            convenienceHints, allowsConvenienceHints(),
            viewer < 0 || manual || lobby() || participants[viewer].bot ? null : automation.get(viewer),
            List.of(), manualTimeout(), settlementView(), dealTicks(), paymentMedium());
    }

    protected final List<RoomAction> roomActions(int seat) {
        if (!occupied(seat) || exitVote != null) return List.of();
        if (lifecycle == Lifecycle.FINISHED) return settlementView() != null && settlementView().standings() && canReturnToLobby(seat)
            ? List.of(new RoomAction(RoomAction.Type.RETURN_TO_LOBBY)) : List.of();
        if (!lobby()) return List.of();
        var actions = new ArrayList<RoomAction>();
        var participant = participants[seat];
        if (!participant.bot) actions.add(new RoomAction(RoomAction.Type.LEAVE_ROOM));
        if (seating.stage == RoomSeating.Stage.POSITIONING && (participant.bot || participant.presence == PlayerPresence.SEATED)
            && (!participant.bot || !participant.ready) && equipped()) actions.add(new RoomAction(RoomAction.Type.READY));
        if (seating.stage == RoomSeating.Stage.DRAWING && seating.winds[seat] < 0)
            for (int tile = 0; tile < capacity; tile++) if ((seating.available & 1 << tile) != 0)
                actions.add(new RoomAction(RoomAction.Type.DRAW_WIND, tile));
        if (seat != host()) return List.copyOf(actions);
        boolean bots = allowsBots();
        if (!full() && bots) actions.add(new RoomAction(RoomAction.Type.FILL_BOTS));
        if (full() && seating.stage == RoomSeating.Stage.GATHERING && equipped())
            actions.add(new RoomAction(RoomAction.Type.BEGIN_SEATING));
        for (int target = 0; target < capacity; target++) {
            var member = participants[target];
            if (target != seat && (member.id == null || member.bot || member.presence == PlayerPresence.DISCONNECTED)) {
                if (bots) addBotChoices(actions, target, member);
                if (member.bot) actions.add(new RoomAction(RoomAction.Type.REMOVE_BOT, target));
            }
            if (target != seat && member.id != null && !member.bot) {
                actions.add(new RoomAction(RoomAction.Type.TRANSFER_HOST, target));
                // When a bot cannot replace an offline player, the host still needs a way to free that seat.
                if (member.presence != PlayerPresence.DISCONNECTED || !bots)
                    actions.add(new RoomAction(RoomAction.Type.KICK, target));
            }
        }
        return List.copyOf(actions);
    }

    public final boolean actRoom(UUID actor, UUID expectedTable, UUID expectedIncarnation, long expectedDecision, int index) {
        if (!tableId.equals(expectedTable) || !incarnation.equals(expectedIncarnation) || expectedDecision != decision) return false;
        var offered = roomActions(actor);
        return index >= 0 && index < offered.size() && actRoom(actor, expectedDecision, offered.get(index));
    }

    final boolean actRoom(UUID actor, long expectedDecision, RoomAction action) {
        if (expectedDecision != decision || !roomActions(actor).contains(action)) return false;
        int seat = seatOf(actor);
        switch (action.type()) {
            case READY -> participants[seat].ready = !participants[seat].ready;
            case LEAVE_ROOM -> removeMember(seat);
            case BEGIN_SEATING -> {
                beginSeating();
            }
            case DRAW_WIND -> {
                seating.draw(seat, action.arguments().get(0));
                if (seating.complete(capacity)) assignSeats();
            }
            case FILL_BOTS -> {
                for (int target = 0; target < capacity; target++) if (!occupied(target)) setBot(target, BotDifficulty.EASY);
            }
            case SET_BOT -> {
                setBotChoice(action.arguments().get(0), action.arguments().get(1));
            }
            case REMOVE_BOT -> {
                int target = action.arguments().get(0);
                if (participants[target].entityBot) removedPlayers.add(participants[target].id);
                removeMember(target);
            }
            case KICK -> {
                int target = action.arguments().get(0);
                removedPlayers.add(participants[target].id);
                removeMember(target);
            }
            case TRANSFER_HOST -> hostId = participants[action.arguments().get(0)].id;
            case RETURN_TO_LOBBY -> returnToLobby(true);
        }
        changed(true);
        if (allReady()) {
            checkDebugTaint();
            startMatch();
            AdvancementFacts.started(this);
        }
        return true;
    }

    private void beginSeating() {
        checkDebugTaint();
        if (fixedSeats()) {
            seating.positioned(capacity);
            resetReadiness();
            rosterChanged();
            return;
        }
        seating.begin(capacity, manual, debug.wallSeed(randomSeed(), 0));
        resetReadiness();
        if (!manual) assignSeats();
    }

    protected final boolean allReady() {
        if (!lobby() || !equipped() || !canStartMatch() || seating.stage != RoomSeating.Stage.POSITIONING || !full()) return false;
        for (int seat = 0; seat < capacity; seat++) {
            var participant = participants[seat];
            if (!participant.ready || (!participant.bot || participant.entityBot) && participant.presence != PlayerPresence.SEATED)
                return false;
        }
        return true;
    }

    protected final void validateRoom() {
        Objects.requireNonNull(tableId);
        Objects.requireNonNull(variant);
        Objects.requireNonNull(lifecycle);
        if (capacity != 3 && capacity != 4
            || participants == null || participants.length != 4 || revision < 1 || decision < 1)
            throw new IllegalStateException("Invalid table room");
        Objects.requireNonNull(seating).validate(capacity);
        var ids = new HashSet<UUID>();
        for (int seat = 0; seat < 4; seat++) {
            Participant participant = Objects.requireNonNull(participants[seat]);
            if (participant.id != null && (seat >= capacity || !ids.add(participant.id)
                || participant.name == null || ReplayMatch.isBlankName(participant.name) || participant.name.length() > 256
                || participant.name.chars().anyMatch(Character::isISOControl)))
                throw new IllegalStateException("Invalid room participant");
            if (participant.entityBot && (!participant.bot || participant.id == null)
                || participant.bot && participant.id == null
                || participant.externalBotId != null && (!participant.bot || participant.entityBot
                    || !participant.externalBotId.matches("[a-z0-9][a-z0-9_-]{0,63}")))
                throw new IllegalStateException("Invalid room bot");
            Objects.requireNonNull(participant.botDifficulty);
            if (participant.presence == null) participant.presence = PlayerPresence.DISCONNECTED;
        }
        if (hostId != null && (seatOf(hostId) < 0 || participants[seatOf(hostId)].bot))
            throw new IllegalStateException("Invalid room host");
        if (exitCooldown < 0 || exitCooldown > ExitVote.DURATION_TICKS || exitVoteSequence < 0
            || pendingLeaveDecision != null && (lobby() || seatOf(pendingLeaveDecision) < 0))
            throw new IllegalStateException("Invalid room controls");
        if (exitVote != null && (lobby() || exitVote.ticksLeft() < 1
            || exitVote.ticksLeft() > ExitVote.DURATION_TICKS || exitVote.id() > exitVoteSequence
            || exitVote.required() < 2
            || exitVote.required() != Arrays.stream(participants).limit(capacity)
                .filter(member -> member.id != null && !member.bot).count()
            || !exitVote.agreed().contains(exitVote.requester())
            || exitVote.agreed().size() >= exitVote.required()
            || new HashSet<>(exitVote.agreed()).size() != exitVote.agreed().size()
            || exitVote.agreed().stream().anyMatch(seat -> seat < 0 || seat >= capacity
                || participants[seat].id == null || participants[seat].bot)))
            throw new IllegalStateException("Invalid room exit vote");
    }

    /** Mutable only on the server thread. It contains no tiles, points or rule state. */
    protected static final class Participant {
        UUID id;
        String name = "";
        boolean bot;
        boolean entityBot;
        BotDifficulty botDifficulty = BotDifficulty.EASY;
        String externalBotId;
        boolean ready;
        transient PlayerPresence presence = PlayerPresence.DISCONNECTED;
        transient int awayTicks;
        transient boolean presenceKnown;

        TableParticipant snapshot() {
            return new TableParticipant(id, name, bot, entityBot, botDifficulty, externalBotId, ready);
        }

        static Participant restore(TableParticipant saved) {
            var participant = new Participant();
            participant.id = saved.id();
            participant.name = saved.name();
            participant.bot = saved.bot();
            participant.entityBot = saved.entityBot();
            participant.botDifficulty = saved.difficulty();
            participant.externalBotId = saved.externalBotId();
            participant.ready = saved.ready();
            return participant;
        }
    }

    public List<TableParticipant> participants() {
        return Arrays.stream(participants).limit(capacity).map(Participant::snapshot).toList();
    }

    /** Common private room state. Neither live presence nor request incarnations survive a reload. */
    public record State(UUID tableId, MahjongVariant variant, int capacity, UUID hostId,
                        List<TableParticipant> participants, RoomSeating.Saved seating,
                        Lifecycle lifecycle, long revision, long decision, long seed, boolean manual,
                        ExitVote exitVote, UUID pendingLeaveDecision, long exitVoteSequence, int exitCooldown,
                        boolean convenienceHints, List<MatchAutomation> automation, SettlementTiming.State settlement) {
        public State {
            Objects.requireNonNull(tableId);
            Objects.requireNonNull(variant);
            Objects.requireNonNull(seating);
            Objects.requireNonNull(lifecycle);
            participants = List.copyOf(participants);
            automation = List.copyOf(automation);
            if (automation.size() != 4 || convenienceHints && !VariantDefinitions.get(variant).supportsConvenienceHints())
                throw new IllegalArgumentException("Invalid automation preferences");
            if (capacity != 3 && capacity != 4
                || participants.size() != 4 || revision < 1 || revision >= Long.MAX_VALUE - 1
                || decision < 1 || decision >= Long.MAX_VALUE - 1 || exitVoteSequence < 0
                || exitCooldown < 0 || exitCooldown > ExitVote.DURATION_TICKS
                || settlement != null && (lifecycle == Lifecycle.LOBBY
                    || settlement.stage() == SettlementTiming.Stage.STANDINGS && lifecycle != Lifecycle.FINISHED))
                throw new IllegalArgumentException("Invalid table session state");
        }
    }

    protected final State saveRoom() {
        validateRoom();
        settlementView();
        return new State(tableId, variant, capacity, hostId,
            Arrays.stream(participants).map(Participant::snapshot).toList(), seating.save(), lifecycle,
            revision, decision, seed, manual, exitVote, pendingLeaveDecision, exitVoteSequence, exitCooldown,
            convenienceHints, automation, settlement.save());
    }

    protected final void restoreRoom(State state) {
        tableId = state.tableId();
        variant = state.variant();
        capacity = state.capacity();
        hostId = state.hostId();
        participants = state.participants().stream().map(Participant::restore).toArray(Participant[]::new);
        seating = RoomSeating.restore(state.seating(), capacity);
        lifecycle = state.lifecycle();
        revision = state.revision();
        decision = state.decision();
        seed = state.seed();
        manual = state.manual();
        convenienceHints = state.convenienceHints();
        automation = new ArrayList<>(state.automation());
        exitVote = state.exitVote();
        pendingLeaveDecision = state.pendingLeaveDecision();
        exitVoteSequence = state.exitVoteSequence();
        exitCooldown = state.exitCooldown();
        settlement.restore(state.settlement());
        dealWaitTicks = 0;
        pendingAdvancements.clear();
        restored();
    }

    public final boolean synchronizeSeats(Map<UUID, Integer> mounted) {
        return synchronizeSeats(mounted, mounted.keySet());
    }
}
