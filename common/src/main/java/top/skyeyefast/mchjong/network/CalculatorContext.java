package top.skyeyefast.mchjong.network;

import java.util.List;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiRules;

/** Seat and round winds are zero-based. A null table opens the standalone calculator. */
public record CalculatorContext(Table table) {
    /**
     * Points are in wind order, with East first. {@code honba} carries the repeat count for Riichi mahjong and the
     * dealer-repeat count for Taiwanese mahjong.
     */
    public record Table(MahjongVariant variant, Object rules, int seatWind, int roundWind, int honba, int deposits,
                        List<Long> points) {
        public Table {
            HandCalculators.get(variant).orElseThrow().setup(rules);
            int seats = rules instanceof RiichiRules riichi ? riichi.players() : 4;
            points = List.copyOf(points);
            if (points.size() != seats || seatWind < 0 || seatWind >= seats || roundWind < 0 || roundWind > 3 || honba < 0 || deposits < 0)
                throw new IllegalArgumentException("Invalid calculator table situation");
        }
    }
}
