package top.skyeyefast.mchjong.engine;

import java.util.List;

/** The score is absent when the native scorer rejects a structurally complete hand. */
public record CalculatorScore(Object nativeScore, boolean qualifies, List<Long> deltas, long winnerGain) {
    public CalculatorScore { deltas = List.copyOf(deltas); }
}
