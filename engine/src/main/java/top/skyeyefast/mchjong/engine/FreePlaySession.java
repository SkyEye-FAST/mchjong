package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;

/** Referee-free physical mahjong table session. TableSession owns room authority and exit voting. */
public final class FreePlaySession extends TableSession {
    private FreePlayProfile profile;
    private int tileSet;
    private List<Integer> stock = List.of();
    private FreePlayTable table;
    private transient FreePlayTableState undoSnapshot;
    private transient ActiveProposal proposal;
    private transient int proposalSequence;
    private transient List<Long> holdings = List.of();
    private transient int centreSticks;
    private transient int randomStep;

    private record ActiveProposal(int id, FreePlayAction.ProposalType type, int proposer,
                                  List<Integer> requiredVoters, List<Integer> agreedVoters, int ticksLeft) {
        int secondsLeft() { return (ticksLeft + 19) / 20; }

        FreePlayView.Proposal view() {
            return new FreePlayView.Proposal(id, type, proposer, requiredVoters, agreedVoters, secondsLeft());
        }
    }

    public FreePlaySession(UUID tableId, long seed) {
        this(tableId, seed, defaultProfile());
    }

    public FreePlaySession(UUID tableId, long seed, FreePlayProfile profile) {
        super(tableId, FreePlayDefinition.FREE_PLAY, Objects.requireNonNull(profile).seats(), seed);
        this.profile = profile;
    }

    private static FreePlayProfile defaultProfile() {
        var profiles = VariantDefinitions.freePlayProfiles();
        if (profiles.isEmpty()) throw new IllegalStateException("No free play equipment profiles registered");
        return profiles.get(0);
    }

    public FreePlayProfile profile() { return profile; }
    public int tileSet() { return tileSet; }
    public FreePlayRules rules() { return new FreePlayRules(profile.id()); }

    private List<Integer> activeTiles() { return profile.tileSets().get(tileSet).tiles(); }

    @Override protected long matchDecision() { return decision; }
    @Override public boolean equipped() { return matchesStock(stock, activeTiles()); }
    @Override public List<Integer> requiredTiles() { return activeTiles(); }
    @Override public PaymentMedium paymentMedium() { return profile.medium(); }
    @Override public int diceCount() { return profile.dice(); }
    @Override public int startingPaymentBalance() { return profile.startingBalance(); }
    @Override public boolean requiresPaymentReserve() { return true; }
    @Override public boolean allowsCompanionPlayers() { return false; }
    @Override protected boolean allowsBots() { return false; }
    @Override public TimeControl timeControl() { return TimeControl.MANUAL; }
    @Override public boolean configureClock(UUID actor, TimeControl control) { return false; }
    @Override public boolean configureManualTimeout(UUID actor, long expectedDecision, boolean enabled) { return false; }
    @Override public List<ReplayMatch> pendingReplays() { return List.of(); }
    @Override public void acknowledgeReplay(UUID id) {}

    @Override public int paymentBalance(int seat) {
        if (seat < 0 || seat >= capacity) return 0;
        if (holdings.isEmpty()) return profile.startingBalance();
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, holdings.get(seat)));
    }

    /** Pushes each seat's drawer point value and centre 1000-point stick count without persisting them. */
    public void updateHoldings(List<Long> points, int centreSticks) {
        var copy = List.copyOf(Objects.requireNonNull(points));
        if (!copy.isEmpty() && copy.size() != capacity)
            throw new IllegalArgumentException("Invalid free play holdings size: " + copy.size());
        if (centreSticks < 0 || profile.medium() != PaymentMedium.POINT_STICKS && centreSticks != 0)
            throw new IllegalArgumentException("Invalid free play centre sticks: " + centreSticks);
        if (holdings.equals(copy) && this.centreSticks == centreSticks) return;
        holdings = copy;
        this.centreSticks = centreSticks;
        changed(false);
    }

    public int centreSticks() { return centreSticks; }

    @Override public TableSignals signals() {
        if (table == null) return super.signals();
        var points = holdings.isEmpty() ? List.<Long>of()
            : holdings.stream().map(profile.medium()::displayScore).toList();
        return signals(table.dealer(), -1, table.wallRemaining(), 0, false, points);
    }

    @Override public boolean configureRules(UUID actor, long expectedDecision, TableRules rules) {
        if (!lobby() || seating.stage != RoomSeating.Stage.GATHERING || exitVote != null
            || !isHost(actor) || expectedDecision != decision || !(rules instanceof FreePlayRules proposed))
            return false;
        var next = VariantDefinitions.freePlayProfile(proposed.profile()).orElse(null);
        if (next == null || next.id().equals(profile.id()) || next.seats() == 3 && participants[3].id != null)
            return false;
        if (profile.seats() != next.seats()) {
            seating = new RoomSeating();
            if (!holdings.isEmpty()) holdings = List.of();
        }
        if (next.medium() != PaymentMedium.POINT_STICKS) centreSticks = 0;
        profile = next;
        tileSet = 0;
        capacity = next.seats();
        if (!stock.isEmpty() && !matchesStock(stock, activeTiles())) stock = List.of();
        resetReadiness();
        changed(true);
        return true;
    }

    public boolean configureTileSet(int index) {
        if (!lobby() || exitVote != null || index < 0 || index >= profile.tileSets().size() || index == tileSet)
            return false;
        tileSet = index;
        if (!stock.isEmpty() && !matchesStock(stock, activeTiles())) stock = List.of();
        resetReadiness();
        changed(true);
        return true;
    }

    @Override public boolean configureEquipment(boolean manual, List<Integer> tiles) {
        Objects.requireNonNull(tiles);
        if (!lobby() || exitVote != null) return false;
        var copy = List.copyOf(tiles);
        if (!copy.isEmpty() && !matchesStock(copy, activeTiles()))
            throw new IllegalArgumentException("Free play requires the configured profile's active tile set");
        if (this.manual == manual && stock.equals(copy)) return false;
        changeTableMode(manual, TimeControl.MANUAL);
        stock = copy;
        resetReadiness();
        changed(true);
        return true;
    }

    @Override protected void startMatch() {
        if (!equipped()) throw new IllegalStateException("Cannot start free play without its complete stock");
        roster(participants(), capacity);
        table = FreePlayTable.create(profile, stock, manual, nextRandom());
        undoSnapshot = null;
        proposal = null;
        if (!manual) beginDeal();
        lifecycle = Lifecycle.PLAYING;
        renewIncarnation();
    }

    @Override protected void clearMatch() {
        table = null;
        undoSnapshot = null;
        proposal = null;
        holdings = List.of();
        centreSticks = 0;
    }

    @Override public boolean requestExit(UUID actor) {
        boolean accepted = super.requestExit(actor);
        if (accepted && proposal != null) proposal = null;
        return accepted;
    }

    @Override public void tick() {
        boolean active = tickRoom();
        if (table == null) return;
        if (!active) {
            if (paused() && exitVote == null) tickProposal();
            return;
        }
        if (tickDeal()) return;
        tickProposal();
    }

    private void tickProposal() {
        if (proposal == null) return;
        if (proposal.ticksLeft() <= 1) {
            proposal = null;
            changed(false);
        } else {
            int previousSeconds = proposal.secondsLeft();
            proposal = new ActiveProposal(proposal.id(), proposal.type(), proposal.proposer(),
                proposal.requiredVoters(), proposal.agreedVoters(), proposal.ticksLeft() - 1);
            if (proposal.secondsLeft() != previousSeconds) changed(false);
        }
    }

    /** Applies a physical table action or proposal vote from a seated human participant. */
    public boolean act(UUID actor, UUID expectedTable, UUID expectedIncarnation, long expectedSequence, FreePlayAction action) {
        if (action == null || !tableId.equals(expectedTable) || !incarnation.equals(expectedIncarnation)
            || table == null || lifecycle != Lifecycle.PLAYING || paused() || exitVote != null || dealing())
            return false;
        if (action.type() != FreePlayAction.Type.ANSWER && expectedSequence != table.sequence()) return false;
        int seat = viewerSeat(actor);
        if (seat < 0 || participants[seat].bot) return false;
        return switch (action.type()) {
            case PROPOSE -> propose(seat, action.arguments());
            case ANSWER -> answer(seat, action.arguments());
            default -> actTable(seat, action);
        };
    }

    /** Clears the one-step undo snapshot after the table switches to a different physical box. */
    public void clearUndo() {
        if (undoSnapshot == null) return;
        undoSnapshot = null;
        changed(false);
    }

    private boolean actTable(int seat, FreePlayAction action) {
        var before = table.save();
        if (!table.apply(seat, action, stock, nextRandom())) return false;
        undoSnapshot = before;
        proposal = null;
        changed(false);
        return true;
    }

    private boolean propose(int seat, List<Integer> arguments) {
        if (proposal != null || arguments.size() != 1) return false;
        int ordinal = arguments.get(0);
        var types = FreePlayAction.ProposalType.values();
        if (ordinal < 0 || ordinal >= types.length) return false;
        var type = types[ordinal];
        if (type == FreePlayAction.ProposalType.UNDO && undoSnapshot == null) return false;
        if (type == FreePlayAction.ProposalType.COLLECT && table.allLoose()) return false;
        var required = new ArrayList<Integer>(capacity - 1);
        for (int other = 0; other < capacity; other++) {
            if (other != seat && occupied(other) && !participants[other].bot
                && participants[other].presence == PlayerPresence.SEATED) {
                required.add(other);
            }
        }
        if (required.isEmpty()) {
            executeProposal(type);
        } else {
            proposal = new ActiveProposal(++proposalSequence, type, seat, List.copyOf(required), List.of(),
                ExitVote.DURATION_TICKS);
        }
        changed(false);
        return true;
    }

    private boolean answer(int seat, List<Integer> arguments) {
        if (proposal == null || arguments.size() != 2) return false;
        int id = arguments.get(0);
        int agree = arguments.get(1);
        if (id != proposal.id() || agree != 0 && agree != 1
            || !proposal.requiredVoters().contains(seat) || proposal.agreedVoters().contains(seat))
            return false;
        if (agree == 0) {
            proposal = null;
            changed(false);
            return true;
        }
        var agreed = new ArrayList<>(proposal.agreedVoters());
        agreed.add(seat);
        if (agreed.size() == proposal.requiredVoters().size()) {
            var type = proposal.type();
            proposal = null;
            executeProposal(type);
        } else {
            proposal = new ActiveProposal(proposal.id(), proposal.type(), proposal.proposer(),
                proposal.requiredVoters(), List.copyOf(agreed), proposal.ticksLeft());
        }
        changed(false);
        return true;
    }

    private void executeProposal(FreePlayAction.ProposalType type) {
        switch (type) {
            case UNDO -> {
                long nextSequence = table.sequence() + 1;
                table = FreePlayTable.restore(profile, activeTiles(), manual, undoSnapshot);
                table.advanceSequence(nextSequence);
                undoSnapshot = null;
            }
            case COLLECT -> {
                undoSnapshot = table.save();
                table.collect(stock, manual, nextRandom());
                if (!manual) beginDeal();
            }
        }
    }

    private Random nextRandom() {
        return new Random(debug.wallSeed(TableSession.randomSeed(), randomStep++));
    }

    /** An absent player or spectator receives a viewerSeat of -1 with all concealed information removed. */
    public View view(UUID recipient) {
        if (table == null) return null;
        boolean blocked = paused() || exitVote != null;
        var projected = FreePlayView.project(profile, tileSet, manual, table, viewerSeat(recipient),
            proposal == null ? null : proposal.view(), undoSnapshot != null, holdings, centreSticks, dealWaitTicks);
        return new View(tableId, incarnation, revision, participants(), seated(), blocked, projected);
    }

    public State save() {
        return new State(State.FORMAT, saveRoom(), profile.id(), stock, table == null ? null : table.save());
    }

    public static FreePlaySession restore(State state) {
        Objects.requireNonNull(state);
        var profile = VariantDefinitions.freePlayProfile(state.profile())
            .orElseThrow(() -> FreePlayProfile.missingProfile(state.profile()));
        var session = new FreePlaySession(state.room().tableId(), state.room().seed(), profile);
        session.restoreRoom(state.room());
        session.stock = state.stock();
        session.tileSet = state.stock().isEmpty() ? 0 : matchingTileSet(profile, state.stock());
        if (session.tileSet < 0) throw new IllegalArgumentException("Invalid free play stock");
        if (state.table() != null) {
            roster(session.participants(), profile.seats());
            session.table = FreePlayTable.restore(profile, session.activeTiles(), session.manual, state.table());
        } else if (session.participants().stream().anyMatch(TableParticipant::bot)) {
            throw new IllegalArgumentException("Free play does not allow computer players");
        }
        return session;
    }

    static int matchingTileSet(FreePlayProfile profile, List<Integer> tiles) {
        var sets = profile.tileSets();
        for (int i = 0; i < sets.size(); i++) {
            if (matchesStock(tiles, sets.get(i).tiles())) return i;
        }
        return -1;
    }

    static boolean matchesStock(List<Integer> tiles, List<Integer> expected) {
        if (tiles.size() != expected.size()) return false;
        return tiles.stream().sorted().toList().equals(expected.stream().sorted().toList());
    }

    private static List<TableParticipant> roster(List<TableParticipant> participants, int seats) {
        var copy = List.copyOf(participants);
        var identities = new HashSet<UUID>();
        if (copy.size() != seats || copy.stream().anyMatch(player -> player.id() == null || player.bot()
            || !identities.add(player.id())))
            throw new IllegalArgumentException("Free play requires distinct human participants in seat order");
        return copy;
    }

    public record State(int format, TableSession.State room, String profile, List<Integer> stock,
                        FreePlayTableState table) {
        public static final int FORMAT = 1;

        public State {
            Objects.requireNonNull(room);
            Objects.requireNonNull(profile);
            stock = List.copyOf(Objects.requireNonNull(stock));
            var resolved = VariantDefinitions.freePlayProfile(profile)
                .orElseThrow(() -> FreePlayProfile.missingProfile(profile));
            int matched = stock.isEmpty() ? 0 : matchingTileSet(resolved, stock);
            boolean active = table != null;
            if (format != FORMAT || room.variant() != FreePlayDefinition.FREE_PLAY
                || room.capacity() != resolved.seats()
                || room.lifecycle() == Lifecycle.FINISHED || room.settlement() != null
                || (room.lifecycle() == Lifecycle.LOBBY) == active
                || matched < 0
                || active && stock.isEmpty()
                || room.participants().stream().anyMatch(TableParticipant::bot))
                throw new IllegalArgumentException("Invalid free play table save");
            if (active) FreePlayTable.validateState(resolved, resolved.tileSets().get(matched).tiles(), room.manual(), table);
        }
    }

    public record View(UUID tableId, UUID incarnation, long revision, List<TableParticipant> participants,
                       int seated, boolean paused, FreePlayView table) {
        public View {
            Objects.requireNonNull(tableId);
            Objects.requireNonNull(incarnation);
            Objects.requireNonNull(table);
            participants = roster(participants, table.seatCount());
            if (revision < 1 || seated < 0 || seated >= (1 << table.seatCount())
                || table.viewerSeat() >= 0 && (seated & (1 << table.viewerSeat())) == 0)
                throw new IllegalArgumentException("Invalid free play table view");
        }
    }
}
