package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.Objects;

/** Public spectator-visible state of one mahjong table. */
@VariantApi
public record TableSignals(boolean playing, boolean finished, int seated, int dealer, int turn,
                           int remaining, int winners, boolean handEnded, List<Long> points) {
    public static final TableSignals EMPTY = new TableSignals(false, false, 0, -1, -1, 0, 0, false, List.of());

    public TableSignals {
        points = List.copyOf(Objects.requireNonNull(points));
        if (seated < 0 || seated > 4 || dealer < -1 || dealer > 3 || turn < -1 || turn > 3
            || remaining < 0 || winners < 0 || winners > 15
            || !points.isEmpty() && points.size() != 3 && points.size() != 4) {
            throw new IllegalArgumentException("Invalid table signals");
        }
    }
}
