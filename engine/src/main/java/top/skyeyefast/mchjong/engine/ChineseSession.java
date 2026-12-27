package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Shared room controls for the four-seat variants with one built-in bot choice. */
abstract class ChineseSession extends TableSession {
    TimeControl timeControl = TimeControl.DEFAULT;
    final List<TimeControl.Clock> clocks = new ArrayList<>();
    int age;

    ChineseSession(UUID tableId, MahjongVariant variant, long seed) {
        super(tableId, variant, 4, seed);
    }

    @Override public TimeControl timeControl() { return timeControl; }

    @Override public boolean configureClock(UUID actor, TimeControl control) {
        if (!lobby() || exitVote != null || !isHost(actor)) return false;
        timeControl = Objects.requireNonNull(control);
        resetReadiness();
        changed(true);
        return true;
    }

    final void resetDecision(boolean newHand) {
        if (newHand) {
            resetAutomation();
            beginDeal();
        }
        age = 0;
        for (int seat = 0; seat < capacity; seat++) {
            int reserve = newHand ? timeControl.reserveSeconds() * 20 : clocks.get(seat).reserveTicks();
            var clock = new TimeControl.Clock(timeControl.moveSeconds() * 20, reserve, false);
            if (clocks.size() <= seat) clocks.add(clock);
            else clocks.set(seat, clock);
        }
    }

    @Override public boolean allowsCompanionPlayers() { return worldPolicy.allowCompanionPlayers(); }
    @Override protected boolean allowsBots() { return worldPolicy.allowBots(); }
    @Override protected boolean canReturnToLobby(int seat) { return seat == host(); }

    @Override protected void addBotChoices(List<RoomAction> actions, int target, Participant member) {
        if (!member.bot) actions.add(new RoomAction(RoomAction.Type.SET_BOT, List.of(target, 0)));
    }

    @Override protected void setBotChoice(int target, int choice) {
        if (choice != 0) throw new IllegalArgumentException("Unknown bot for " + variant());
        setBot(target, BotDifficulty.EASY);
    }

    @Override public void configureWorld(WorldPolicy policy) {
        boolean permissionsChanged = worldPolicy.allowBots() != policy.allowBots()
            || worldPolicy.allowCompanionPlayers() != policy.allowCompanionPlayers()
            || worldPolicy.allowCustomRules() != policy.allowCustomRules();
        super.configureWorld(policy);
        if (lobby() && !policy.allowCustomRules() && restorePreset()) {
            resetReadiness();
            permissionsChanged = true;
        }
        if (removeDisallowedLobbyBots() || permissionsChanged) changed(lobby());
    }

    /** Restores a built-in preset if the lobby has custom rules. */
    boolean restorePreset() { return false; }

    static List<TableParticipant> roster(List<TableParticipant> participants) {
        var copy = List.copyOf(participants);
        var identities = new HashSet<UUID>();
        if (copy.size() != 4 || copy.stream().anyMatch(player -> player.id() == null || player.externalBotId() != null
            || player.bot() && player.difficulty() != BotDifficulty.EASY || !identities.add(player.id())))
            throw new IllegalArgumentException("A match requires four distinct participants in seat order");
        return copy;
    }

    static List<ReplayMatch.Participant> recordedRoster(List<TableParticipant> roster) {
        return roster.stream().map(player -> new ReplayMatch.Participant(player.id(), ReplayMatch.recordedName(player.name()), player.bot())).toList();
    }
}
