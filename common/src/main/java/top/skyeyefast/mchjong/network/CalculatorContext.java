package top.skyeyefast.mchjong.network;

import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.MahjongVariant;

/** Seat and round winds are zero-based. A null table opens the standalone calculator. */
public record CalculatorContext(Table table) {
    public record Table(MahjongVariant variant, Object rules, int seatWind, int roundWind, int honba, int deposits) {
        public Table {
            HandCalculators.get(variant).orElseThrow().setup(rules);
            if (seatWind < 0 || seatWind > 3 || roundWind < 0 || roundWind > 3 || honba < 0 || deposits < 0)
                throw new IllegalArgumentException("Invalid calculator table situation");
        }
    }
}
