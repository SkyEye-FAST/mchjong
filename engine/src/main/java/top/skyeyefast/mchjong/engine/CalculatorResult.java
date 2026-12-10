package top.skyeyefast.mchjong.engine;

import java.util.List;

public sealed interface CalculatorResult {
    record Invalid(String reason) implements CalculatorResult {}
    record Incomplete() implements CalculatorResult {}
    record NotReady(int shanten, List<Effective> effective) implements CalculatorResult {
        public NotReady { effective = List.copyOf(effective); }
    }
    record NotWinning(List<Discard> discards) implements CalculatorResult {
        public NotWinning { discards = List.copyOf(discards); }
    }
    record Effective(int kind, int remaining) {}
    record Discard(int kind, int shanten, List<Effective> effective) {
        public Discard { effective = List.copyOf(effective); }
    }
    record Ready(List<Wait> waits) implements CalculatorResult {
        public Ready { waits = List.copyOf(waits); }
    }
    record Wait(int kind, int remaining, CalculatorScore discardWin, CalculatorScore selfDraw) {}
    record Complete(CalculatorScore score) implements CalculatorResult {}
}
