package top.skyeyefast.mchjong.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Denominations and starting supplies for a physical seat drawer. */
public enum PaymentMedium {
    POINT_STICKS(-10000, 100),
    SCORING_CARDS(-500, 1);

    public static final int SCORING_CARD_KIT = 500;

    private final int reserveValue;
    private final int unit;

    PaymentMedium(int reserveValue, int unit) {
        this.reserveValue = reserveValue;
        this.unit = unit;
    }

    public int reserveValue() { return reserveValue; }
    public int unit() { return unit; }

    /** Converts a seat's drawer point total into a displayed score, subtracting the 500-point scoring-card kit. */
    public long displayScore(long drawerPoints) {
        return this == SCORING_CARDS ? drawerPoints - SCORING_CARD_KIT : drawerPoints;
    }

    public Map<Integer, Integer> startingKit(int balance, boolean reserve) {
        var kit = new LinkedHashMap<Integer, Integer>();
        if (this == SCORING_CARDS) {
            kit.put(100, 1);
            kit.put(50, 4);
            kit.put(10, 10);
            kit.put(8, 10);
            kit.put(1, 20);
        } else {
            // Keep small denominations before using larger sticks for the remaining balance.
            for (int denomination : new int[]{100, 1000, 5000}) {
                int count = Math.min(denomination == 100 ? 10 : denomination == 1000 ? 4 : 2, balance / denomination);
                kit.put(denomination, count);
                balance -= count * denomination;
            }
            for (int denomination : new int[]{10000, 5000, 1000, 100}) {
                int count = balance / denomination;
                kit.merge(denomination, count, Integer::sum);
                balance -= count * denomination;
            }
        }
        if (reserve) kit.put(reserveValue, 1);
        return Collections.unmodifiableMap(kit);
    }
}
