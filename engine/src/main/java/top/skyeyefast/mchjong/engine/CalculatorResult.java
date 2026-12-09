package top.skyeyefast.mchjong.engine;

import java.util.List;

public sealed interface CalculatorResult {
    record Invalid(String reason) implements CalculatorResult {}
    record Incomplete() implements CalculatorResult {}
    record NotReady() implements CalculatorResult {}
    record NotWinning() implements CalculatorResult {}
    record Ready(List<Wait> waits) implements CalculatorResult {
        public Ready { waits = List.copyOf(waits); }
    }
    record Wait(int kind, int remaining, CalculatorScore discardWin, CalculatorScore selfDraw) {}
    record Complete(CalculatorScore score) implements CalculatorResult {}
}
