package top.skyeyefast.mchjong.engine;

/** Shared server clock for the receipt, point changes and final standings. */
public final class SettlementTiming {
    public static final int DETAILS_HOLD_TICKS = 5 * 20;
    public static final int POINTS_TICKS = 10 * 20;
    public static final int DRAW_REVEAL_TICKS = 3 * 20;

    public enum Stage { PRESENTATION, POINTS, STANDINGS }

    public record View(Stage stage, int ticks, int skipped) {
        public boolean standings() { return stage == Stage.STANDINGS; }
    }

    public record State(Stage stage, int ticks, int presented, int skipped) {
        public State {
            if (stage == null || ticks < 0 || presented < 0 || presented > 15 || skipped < 0 || skipped > 15)
                throw new IllegalArgumentException("Invalid settlement timing");
        }
    }

    private State state;

    static int receiptTicks(int rows, int winners, boolean voiced) {
        if (winners == 0) return 0;
        int rowTicks = voiced ? ScoreAnnouncements.MAX_VOICE_MILLIS / 50 + 20 : 20;
        int winnerTicks = voiced ? rowTicks + 60 : 60;
        return (voiced ? rowTicks : 0) + rows * rowTicks + winners * (winnerTicks + DETAILS_HOLD_TICKS) + 20;
    }

    void begin(int presentationTicks, int pointsTicks) {
        state = presentationTicks == 0 ? new State(Stage.POINTS, pointsTicks, 0, 0)
            : new State(Stage.PRESENTATION, presentationTicks, 0, 0);
    }

    void standings(int ticks) { state = new State(Stage.STANDINGS, ticks, 0, 0); }
    void clear() { state = null; }
    void restore(State saved) { state = saved; }
    State save() { return state; }
    View view() {
        return state == null ? null : new View(state.stage(), state.stage() == Stage.PRESENTATION ? 0 : state.ticks(), state.skipped());
    }

    boolean acknowledge(int seat) {
        if (state.stage() != Stage.PRESENTATION || (state.presented() & (1 << seat)) != 0) return false;
        state = new State(state.stage(), state.ticks(), state.presented() | (1 << seat), state.skipped());
        return true;
    }

    boolean vote(int seat) {
        int bit = 1 << seat;
        if ((state.skipped() & bit) != 0 || state.stage() == Stage.PRESENTATION && (state.presented() & bit) == 0) return false;
        state = new State(state.stage(), state.ticks(), state.presented(), state.skipped() | bit);
        return true;
    }

    boolean voted(int seatedHumans) {
        return seatedHumans != 0 && (state.skipped() & seatedHumans) == seatedHumans;
    }

    /** Returns true when the current points or standings page can advance. */
    boolean tick(int seatedHumans, int pointsTicks) {
        int left = Math.max(0, state.ticks() - 1);
        if (state.stage() == Stage.PRESENTATION && (left == 0 || (state.presented() & seatedHumans) == seatedHumans)) {
            state = new State(Stage.POINTS, pointsTicks, state.presented(), state.skipped());
            return false;
        }
        state = new State(state.stage(), left, state.presented(), state.skipped());
        return state.stage() != Stage.PRESENTATION && (left == 0 || voted(seatedHumans));
    }
}
