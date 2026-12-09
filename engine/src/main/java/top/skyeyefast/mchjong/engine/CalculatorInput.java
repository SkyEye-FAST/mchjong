package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Meld suppliers and situation seats use wind indices, starting at East. */
public record CalculatorInput(MahjongVariant variant, Object rules, List<Integer> concealed, List<Meld> melds,
                              Integer winningTile, List<Integer> doraIndicators, List<Integer> uraIndicators,
                              List<Integer> flowers, List<Integer> norths, Map<String, String> situation,
                              List<Integer> seen) {
    public CalculatorInput {
        Objects.requireNonNull(variant);
        Objects.requireNonNull(rules);
        concealed = List.copyOf(concealed);
        melds = List.copyOf(melds);
        doraIndicators = List.copyOf(doraIndicators);
        uraIndicators = List.copyOf(uraIndicators);
        flowers = List.copyOf(flowers);
        norths = List.copyOf(norths);
        situation = Map.copyOf(situation);
        seen = List.copyOf(seen);
    }
}
