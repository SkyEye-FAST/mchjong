package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

final class ZungJungWall {
    static final List<Integer> STOCK = List.copyOf(Tile.set(false, RedFives.NONE));

    private final ZungJungOpening opening;
    private final List<Integer> tiles;
    private int front;
    private int tail;
    private int remaining = ZungJungWallLayout.SLOTS - ZungJungWallLayout.DEAD_WALL;

    ZungJungWall(ZungJungGameState.Deal deal) {
        opening = deal.opening();
        tiles = new ArrayList<>(deal.wall());
    }

    static boolean validStock(List<Integer> tiles) {
        return tiles.size() == STOCK.size() && new HashSet<>(tiles).containsAll(STOCK);
    }

    static ZungJungGameState.Deal shuffled(int dealer, List<Integer> stock, long seed, List<Integer> points) {
        var random = new Random(seed);
        var slots = new ArrayList<>(stock);
        Collections.shuffle(slots, random);
        return new ZungJungGameState.Deal(ZungJungOpening.roll(dealer, random), slots, points);
    }

    int remaining() { return remaining; }
    int replacementsTaken() { return tail; }
    List<Integer> tiles() { return List.copyOf(tiles); }

    int nextSlot(boolean replacement) {
        if (remaining == 0) throw new IllegalStateException("The Zung Jung live wall is empty");
        return replacement ? ZungJungWallLayout.replacementSlot(opening, tail) : ZungJungWallLayout.drawSlot(opening, front);
    }

    int draw(boolean replacement) {
        int tile = take(nextSlot(replacement));
        if (replacement) tail++;
        return tile;
    }

    int take(int slot) {
        if (tiles.get(slot) == Tile.ABSENT || slot % 2 == 1 && tiles.get(slot - 1) != Tile.ABSENT)
            throw new IllegalStateException("Invalid Zung Jung wall take");
        int tile = tiles.set(slot, Tile.ABSENT);
        // A supplement transfers one tile from the live end to the dead wall in place.
        remaining--;
        while (front < ZungJungWallLayout.SLOTS && tiles.get(ZungJungWallLayout.drawSlot(opening, front)) == Tile.ABSENT)
            front++;
        return tile;
    }
}
