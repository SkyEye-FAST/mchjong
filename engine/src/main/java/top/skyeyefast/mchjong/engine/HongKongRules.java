package top.skyeyefast.mchjong.engine;

import java.util.List;

public record HongKongRules(boolean flowers) implements TableRules {
    public static final HongKongRules DEFAULT = new HongKongRules(true);
    private static final List<Integer> ORDINARY = List.copyOf(Tile.set(false, RedFives.NONE));
    private static final List<Integer> WITH_FLOWERS = Tile.standard144Set();

    public List<Integer> requiredTiles() { return flowers ? WITH_FLOWERS : ORDINARY; }

    boolean accepts(List<Integer> tiles) {
        return tiles.size() == requiredTiles().size() && tiles.containsAll(requiredTiles());
    }

    static boolean validStock(List<Integer> tiles) {
        return DEFAULT.accepts(tiles) || new HongKongRules(false).accepts(tiles);
    }
}
