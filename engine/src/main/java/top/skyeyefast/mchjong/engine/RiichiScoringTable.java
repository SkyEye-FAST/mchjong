package top.skyeyefast.mchjong.engine;

import java.util.List;

/** Standard four-player Riichi mahjong scoring lookup table for wall charts, viewers and tests. */
public final class RiichiScoringTable {
    public static final List<Integer> FU_ROWS = List.of(20, 25, 30, 40, 50, 60, 70, 80, 90, 100, 110);
    public static final List<Integer> COMPACT_FU_ROWS = List.of(20, 25, 30, 40, 50, 60, 70);
    public static final List<Integer> HAN_COLUMNS = List.of(1, 2, 3, 4);

    private static final List<Limit> LIMITS = List.of(
        new Limit("mangan", 2000, 8000, 2000, 4000, 12000, 4000),
        new Limit("haneman", 3000, 12000, 3000, 6000, 18000, 6000),
        new Limit("baiman", 4000, 16000, 4000, 8000, 24000, 8000),
        new Limit("sanbaiman", 6000, 24000, 6000, 12000, 36000, 12000),
        new Limit("yakuman", 8000, 32000, 8000, 16000, 48000, 16000)
    );

    public record Cell(
        int han,
        int fu,
        boolean ronAllowed,
        boolean tsumoAllowed,
        boolean mangan,
        boolean kiriageCandidate,
        int childRon,
        int childTsumoChild,
        int childTsumoDealer,
        int dealerRon,
        int dealerTsumoEach
    ) {}

    public record Limit(
        String id,
        int basePoints,
        int childRon,
        int childTsumoChild,
        int childTsumoDealer,
        int dealerRon,
        int dealerTsumoEach
    ) {}

    private RiichiScoringTable() {}

    public static Cell cell(int han, int fu, boolean kiriageMangan) {
        if (han < 1 || han > 4 || !FU_ROWS.contains(fu)) {
            throw new IllegalArgumentException("Unsupported han/fu combination: " + han + " han, " + fu + " fu");
        }
        boolean ronAllowed = !(fu == 20 || (fu == 25 && han == 1));
        boolean tsumoAllowed = !(fu == 20 && han == 1) && !(fu == 25 && han <= 2) && !(fu == 110 && han == 1);
        boolean kiriageCandidate = (han == 4 && fu == 30) || (han == 3 && fu == 60);
        int rawBase = fu * (1 << (han + 2));
        boolean mangan = rawBase >= 2000 || (kiriageMangan && kiriageCandidate);
        int base = mangan ? 2000 : rawBase;
        return new Cell(
            han,
            fu,
            ronAllowed,
            tsumoAllowed,
            mangan,
            kiriageCandidate,
            ronAllowed ? ceil100(base * 4) : 0,
            tsumoAllowed ? ceil100(base) : 0,
            tsumoAllowed ? ceil100(base * 2) : 0,
            ronAllowed ? ceil100(base * 6) : 0,
            tsumoAllowed ? ceil100(base * 2) : 0
        );
    }

    public static List<Limit> limits() {
        return LIMITS;
    }

    private static int ceil100(int points) {
        return ((points + 99) / 100) * 100;
    }
}
