package top.skyeyefast.mchjong.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Detached Washizu mahjong series state: team stake allowances, hand charges, dealer and fixed roster. */
public record WashizuSeries(int hanchan, int totalHanchan, int initialDealer,
                            int challengerInitial, int challengerRemaining,
                            int defenderInitial, int defenderRemaining,
                            List<RiichiView.Washizu.Charge> charges,
                            RiichiView.Washizu.Outcome outcome,
                            List<UUID> roster) {
    static final int CHALLENGER_PRINCIPAL = 0;
    static final int CHALLENGER_PARTNER = 1;
    static final int DEFENDER_PRINCIPAL = 2;
    static final int DEFENDER_PARTNER = 3;

    static boolean isPrincipal(int seat) {
        return seat == CHALLENGER_PRINCIPAL || seat == DEFENDER_PRINCIPAL;
    }

    static boolean isPartner(int seat) {
        return seat == CHALLENGER_PARTNER || seat == DEFENDER_PARTNER;
    }

    static int principalOf(int partnerSeat) {
        return isPartner(partnerSeat) ? partnerSeat - 1 : -1;
    }

    static boolean isPartnerOf(int seat, int principalSeat) {
        return isPartner(seat) && seat - 1 == principalSeat;
    }

    /** Danger weight for [target] as seen by [viewer] in Washizu mahjong; 0.0 for own teammate. */
    static double dangerWeight(int viewer, int target) {
        if (viewer < 0 || viewer >= 4 || target < 0 || target >= 4 || viewer / 2 == target / 2) return 0.0;
        if (isPrincipal(viewer)) return isPrincipal(target) ? 2.0 : 1.0;
        return isPrincipal(target) ? 1.0 : 0.5;
    }

    public WashizuSeries {
        charges = List.copyOf(charges);
        roster = List.copyOf(roster);
        Objects.requireNonNull(outcome);
        if (hanchan < 1 || totalHanchan < 1 || hanchan > totalHanchan
            || initialDealer < 0 || initialDealer >= 4
            || challengerInitial <= 0 || defenderInitial <= 0
            || challengerRemaining < 0 || challengerRemaining > challengerInitial
            || defenderRemaining < 0 || defenderRemaining > defenderInitial
            || roster.size() != 4 || new HashSet<>(roster).size() != 4
            || challengerRemaining == 0 && outcome != RiichiView.Washizu.Outcome.DEFENDER
            || challengerRemaining > 0 && defenderRemaining == 0 && outcome != RiichiView.Washizu.Outcome.CHALLENGER
            || challengerRemaining > 0 && defenderRemaining > 0
                && (outcome == RiichiView.Washizu.Outcome.DEFENDER
                    || outcome == RiichiView.Washizu.Outcome.CHALLENGER && hanchan < totalHanchan))
            throw new IllegalArgumentException("Invalid Washizu series state");
    }

    static WashizuSeries start(RiichiRules rules, int initialDealer, List<UUID> roster) {
        return new WashizuSeries(1, rules.washizuHanchan(), initialDealer,
            rules.washizuChallengerStake(), rules.washizuChallengerStake(),
            rules.washizuDefenderStake(), rules.washizuDefenderStake(),
            List.of(), RiichiView.Washizu.Outcome.NONE, roster);
    }

    boolean finished() { return outcome != RiichiView.Washizu.Outcome.NONE; }
    boolean exhausted() { return challengerRemaining == 0 || defenderRemaining == 0; }

    boolean matchesRules(RiichiRules rules) {
        return rules.preset() == RiichiPreset.WASHIZU
            && totalHanchan == rules.washizuHanchan()
            && challengerInitial == rules.washizuChallengerStake()
            && defenderInitial == rules.washizuDefenderStake();
    }

    WashizuSeries nextHanchan() {
        if (finished() || hanchan >= totalHanchan) throw new IllegalStateException("Washizu series cannot continue");
        return new WashizuSeries(hanchan + 1, totalHanchan, initialDealer,
            challengerInitial, challengerRemaining, defenderInitial, defenderRemaining,
            List.of(), RiichiView.Washizu.Outcome.NONE, roster);
    }

    WashizuSeries clearCharges() {
        return charges.isEmpty() ? this : new WashizuSeries(hanchan, totalHanchan, initialDealer,
            challengerInitial, challengerRemaining, defenderInitial, defenderRemaining,
            List.of(), outcome, roster);
    }

    WashizuSeries applyDirectTransfers(List<PointTransfer> transfers) {
        long challengerPaid = 0;
        long defenderPaid = 0;
        for (var transfer : transfers) {
            if (transfer.payer() == CHALLENGER_PRINCIPAL && transfer.receiver() == DEFENDER_PRINCIPAL) {
                challengerPaid += transfer.points();
            } else if (transfer.payer() == DEFENDER_PRINCIPAL && transfer.receiver() == CHALLENGER_PRINCIPAL) {
                defenderPaid += transfer.points();
            }
        }
        int challengerNext = challengerRemaining;
        int defenderNext = defenderRemaining;
        var nextCharges = new ArrayList<RiichiView.Washizu.Charge>();
        if (challengerPaid > 0) {
            int amount = (int) Math.min(Integer.MAX_VALUE, challengerPaid);
            int deducted = Math.min(amount, challengerRemaining);
            challengerNext = challengerRemaining - deducted;
            if (deducted > 0) {
                nextCharges.add(new RiichiView.Washizu.Charge(RiichiView.Washizu.Team.CHALLENGER, deducted,
                    RiichiView.Washizu.Reason.DIRECT_TRANSFER));
            }
        }
        if (defenderPaid > 0) {
            int amount = (int) Math.min(Integer.MAX_VALUE, defenderPaid);
            int deducted = Math.min(amount, defenderRemaining);
            defenderNext = defenderRemaining - deducted;
            if (deducted > 0) {
                nextCharges.add(new RiichiView.Washizu.Charge(RiichiView.Washizu.Team.DEFENDER, deducted,
                    RiichiView.Washizu.Reason.DIRECT_TRANSFER));
            }
        }
        var nextOutcome = challengerNext == 0 ? RiichiView.Washizu.Outcome.DEFENDER
            : defenderNext == 0 ? RiichiView.Washizu.Outcome.CHALLENGER
            : RiichiView.Washizu.Outcome.NONE;
        return new WashizuSeries(hanchan, totalHanchan, initialDealer,
            challengerInitial, challengerNext, defenderInitial, defenderNext,
            nextCharges, nextOutcome, roster);
    }

    WashizuSeries applyEndOfHanchan(double challengerScore, double defenderScore) {
        if (finished()) return this;
        long rounded = BigDecimal.valueOf(challengerScore).subtract(BigDecimal.valueOf(defenderScore)).abs()
            .movePointRight(1).setScale(0, RoundingMode.HALF_UP).longValueExact() * 100L;
        int amount = (int) Math.min(Integer.MAX_VALUE, rounded);
        int challengerNext = challengerRemaining;
        int defenderNext = defenderRemaining;
        var nextCharges = new ArrayList<>(charges);
        if (amount > 0 && challengerScore < defenderScore) {
            int deducted = Math.min(amount, challengerRemaining);
            challengerNext = challengerRemaining - deducted;
            if (deducted > 0) {
                nextCharges.add(new RiichiView.Washizu.Charge(RiichiView.Washizu.Team.CHALLENGER, deducted,
                    RiichiView.Washizu.Reason.END_OF_HANCHAN));
            }
        } else if (amount > 0 && defenderScore < challengerScore) {
            int deducted = Math.min(amount, defenderRemaining);
            defenderNext = defenderRemaining - deducted;
            if (deducted > 0) {
                nextCharges.add(new RiichiView.Washizu.Charge(RiichiView.Washizu.Team.DEFENDER, deducted,
                    RiichiView.Washizu.Reason.END_OF_HANCHAN));
            }
        }
        var nextOutcome = challengerNext == 0 ? RiichiView.Washizu.Outcome.DEFENDER
            : defenderNext == 0 ? RiichiView.Washizu.Outcome.CHALLENGER
            : hanchan >= totalHanchan ? RiichiView.Washizu.Outcome.CHALLENGER
            : RiichiView.Washizu.Outcome.NONE;
        return new WashizuSeries(hanchan, totalHanchan, initialDealer,
            challengerInitial, challengerNext, defenderInitial, defenderNext,
            nextCharges, nextOutcome, roster);
    }

    RiichiView.Washizu view() {
        return new RiichiView.Washizu(hanchan, totalHanchan, challengerInitial, challengerRemaining,
            defenderInitial, defenderRemaining, charges, outcome);
    }
}
