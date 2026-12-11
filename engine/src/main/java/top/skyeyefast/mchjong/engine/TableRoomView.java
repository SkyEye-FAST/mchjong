package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Public room information and recipient-specific room controls; never contains rule-state tiles. */
@VariantApi
public record TableRoomView(UUID tableId, UUID incarnation, long revision, long decision,
                            MahjongVariant variant, TableSession.Lifecycle lifecycle,
                            int host, int viewerSeat, boolean manual, boolean equipped, boolean paused,
                            RoomSeating.Stage seating, List<Integer> availableWinds, List<Seat> seats,
                            List<RoomAction> actions, ExitVote exitVote, boolean leaveDecision,
                            boolean convenienceHints, boolean allowConvenienceHints, MatchAutomation automation,
                            List<PreparationProblem> equipmentProblems, boolean manualTimeout, SettlementTiming.View settlement,
                            int dealTicks, PaymentMedium paymentMedium) {
    public TableRoomView {
        Objects.requireNonNull(tableId);
        Objects.requireNonNull(incarnation);
        Objects.requireNonNull(variant);
        Objects.requireNonNull(lifecycle);
        Objects.requireNonNull(seating);
        Objects.requireNonNull(paymentMedium);
        availableWinds = List.copyOf(availableWinds);
        seats = List.copyOf(seats);
        actions = List.copyOf(actions);
        equipmentProblems = List.copyOf(equipmentProblems);
        var definition = VariantDefinitions.get(variant);
        if (revision < 1 || decision < 1 || !definition.seatCounts().contains(seats.size())
            || host < -1 || host >= seats.size() || viewerSeat < -1 || viewerSeat >= seats.size()
            || viewerSeat < 0 && (!actions.isEmpty() || leaveDecision || automation != null)
            || automation != null && (manual || lifecycle == TableSession.Lifecycle.LOBBY || seats.get(viewerSeat).participant().bot())
            || convenienceHints && !allowConvenienceHints || manualTimeout && !manual
            || dealTicks < 0 || manual && dealTicks != 0
            || (convenienceHints || allowConvenienceHints) && !definition.supportsConvenienceHints())
            throw new IllegalArgumentException("Invalid room view");
    }

    public boolean lobby() { return lifecycle == TableSession.Lifecycle.LOBBY; }
    public boolean supportsConvenienceHints() { return VariantDefinitions.get(variant).supportsConvenienceHints(); }

    public TableRoomView withEquipmentProblems(List<PreparationProblem> problems) {
        return new TableRoomView(tableId, incarnation, revision, decision, variant, lifecycle, host, viewerSeat,
            manual, equipped, paused, seating, availableWinds, seats, actions, exitVote, leaveDecision,
            convenienceHints, allowConvenienceHints, automation, problems, manualTimeout, settlement, dealTicks,
            paymentMedium);
    }

    public record Seat(TableParticipant participant, PlayerPresence presence, int wind) {
        public Seat {
            Objects.requireNonNull(participant);
            if (wind < -1 || wind > 3) throw new IllegalArgumentException("Invalid room wind");
        }
    }
}
